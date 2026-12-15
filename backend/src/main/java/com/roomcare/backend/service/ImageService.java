package com.roomcare.backend.service;

import com.roomcare.backend.entity.*;
import com.roomcare.backend.entity.UploadedImage.Purpose;
import com.roomcare.backend.repository.UploadedImageRepository;
import com.roomcare.backend.util.PhoneNumberUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@EnableScheduling
@Slf4j
public class ImageService {
    private static final Pattern IMAGE_PATH = Pattern.compile("/api/images/([0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})");
    private final UploadedImageRepository images;
    private final ImageStorage storage;

    public String upload(User user, Purpose purpose, MultipartFile file) throws IOException {
        Role required = purpose == Purpose.ROOM ? Role.LANDLORD : Role.TENANT;
        if (user.getRole() != required) throw new AccessDeniedException("Không có quyền tải loại ảnh này");
        UploadedImage image = storage.store(file, user.getId(), purpose);
        try {
            images.saveAndFlush(image);
            return image.url();
        } catch (RuntimeException e) {
            storage.delete(image);
            throw e;
        }
    }

    // Called inside the form's transaction. Keep the lock until the record is committed.
    public String reference(String value, Purpose purpose, Long userId) {
        if (value == null || value.isBlank()) return null;
        String url = value.trim();
        var match = IMAGE_PATH.matcher(url);
        if (match.matches()) {
            UploadedImage image = images.lockById(match.group(1))
                    .filter(i -> i.getPurpose() == purpose && i.getUploaderId().equals(userId))
                    .filter(i -> storage.read(i) != null)
                    .orElseThrow(() -> new IllegalArgumentException("Ảnh không hợp lệ hoặc đã hết hạn. Vui lòng chọn lại"));
            return image.url();
        }
        // Older clients may still send HTTP(S) links. New identity photos must be managed.
        if (purpose != Purpose.GUEST_FRONT && purpose != Purpose.GUEST_BACK
                && url.matches("(?i)https?://\\S+")) {
            URI uri = URI.create(url);
            if (uri.getHost() != null && uri.getUserInfo() == null) return url;
        }
        throw new IllegalArgumentException("Đường dẫn ảnh không hợp lệ");
    }

    public record Download(Resource file, String contentType) {}

    @Transactional(readOnly = true)
    public Optional<Download> download(User user, String id) {
        if (!IMAGE_PATH.matcher("/api/images/" + id).matches()) return Optional.empty();
        return images.findById(id)
                .filter(image -> canRead(user, image))
                .flatMap(image -> Optional.ofNullable(storage.read(image))
                        .map(file -> new Download(file, image.getContentType())));
    }

    private boolean canRead(User user, UploadedImage image) {
        String url = image.url();
        return switch (image.getPurpose()) {
            // Marketplace lists rooms to authenticated tenants regardless of occupancy.
            case ROOM -> images.rooms(url).stream().anyMatch(room ->
                    user.getRole() == Role.TENANT || owns(user, room.getProperty().getLandlord()));
            case INCIDENT -> images.incidents(url).stream().anyMatch(incident ->
                    owns(user, incident.getTenant().getLandlord()) || rents(user, incident.getTenant(), image));
            case PAYMENT_PROOF -> images.invoices(url).stream().anyMatch(invoice ->
                    owns(user, invoice.getLandlord()) || (invoice.getStatus() != InvoiceStatus.DRAFT
                            && invoice.getStatus() != InvoiceStatus.CANCELLED && rents(user, invoice.getTenant(), image)));
            case GUEST_FRONT, GUEST_BACK -> images.stays(url).stream().anyMatch(stay ->
                    owns(user, stay.getLandlord()) || rents(user, stay.getTenant(), image));
        };
    }

    private boolean owns(User user, User landlord) {
        return user.getRole() == Role.LANDLORD && landlord != null && user.getId().equals(landlord.getId());
    }

    private boolean rents(User user, Tenant tenant, UploadedImage image) {
        if (user.getRole() != Role.TENANT || tenant == null) return false;
        if (tenant.getUser() != null) return user.getId().equals(tenant.getUser().getId());
        // Legacy profiles can be matched by contact before an account is linked.
        return image.getUploaderId().equals(user.getId()) && (
                (user.getEmail() != null && !user.getEmail().isBlank() && user.getEmail().equalsIgnoreCase(tenant.getEmail()))
                || (tenant.getPhone() != null && PhoneNumberUtils.lookupVariants(user.getPhone()).contains(tenant.getPhone())));
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void removeOrphans() {
        var cutoff = Instant.now().minus(Duration.ofHours(24));
        for (String id : images.orphanIds(cutoff, PageRequest.of(0, 100))) {
            // A form may have committed since the candidate query. Check all five fields again under lock.
            var image = images.lockById(id);
            if (image.isEmpty() || images.countUnreferenced(id) == 0) continue;
            try {
                storage.delete(image.get());
                images.delete(image.get());
            } catch (IOException ex) {
                log.warn("Không thể dọn tệp ảnh {}", id, ex);
            }
        }
    }
}
