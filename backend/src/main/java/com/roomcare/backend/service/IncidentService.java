package com.roomcare.backend.service;

import com.roomcare.backend.dto.PageResponse;
import com.roomcare.backend.dto.incident.*;
import com.roomcare.backend.entity.*;
import com.roomcare.backend.repository.BookingRequestRepository;
import com.roomcare.backend.repository.IncidentRepository;
import com.roomcare.backend.repository.InvoiceRepository;
import com.roomcare.backend.repository.RoomRepository;
import com.roomcare.backend.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class IncidentService {
    private final IncidentRepository incidents;
    private final TenantRepository tenants;
    private final NotificationService notifications;
    private final InvoiceRepository invoiceRepository;
    private final BookingRequestRepository bookingRequestRepository;
    private final RoomRepository roomRepository;
    private final HealthScoreService healthScoreService;
    private final ImageService images;

    @Transactional(readOnly = true)
    public PageResponse<IncidentResponse> list(User user, Incident.Status status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new RuntimeException("Trang phải từ 0 và kích thước từ 1 đến 100");
        }
        Optional<Tenant> tenantOpt = optionalTenantFor(user);
        if (tenantOpt.isEmpty()) {
            return PageResponse.of(List.of(), page, size, 0, 0);
        }
        Long tenantId = tenantOpt.get().getId();
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var result = status == null ? incidents.findByTenantId(tenantId, pageable)
                : incidents.findByTenantIdAndStatus(tenantId, status, pageable);
        return PageResponse.of(result.map(IncidentResponse::from).getContent(), page, size,
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public IncidentResponse get(User user, Long id) {
        return incidents.findByIdAndTenantId(id, tenantFor(user).getId()).map(IncidentResponse::from)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy sự cố"));
    }

    @Transactional
    public IncidentResponse create(User user, CreateIncidentRequest request) {
        Tenant tenant = tenants.findByUserId(user.getId())
                .or(() -> tenants.findFirstByEmailIgnoreCaseOrPhone(user.getEmail(), user.getPhone()))
                .orElseThrow(() -> new RuntimeException("Bạn cần đang thuê phòng để gửi báo cáo sự cố"));

        Incident incident = new Incident();
        incident.setTenant(tenant);
        Room resolvedRoom = resolveTenantRoom(user, tenant);
        incident.setRoom(resolvedRoom);
        incident.setType(request.type());
        incident.setTitle(request.title().trim());
        incident.setDescription(request.description().trim());
        incident.setPriority(request.priority());
        incident.setImageUrl(images.reference(request.imageUrl(), UploadedImage.Purpose.INCIDENT, user.getId()));
        incidents.saveAndFlush(incident);

        if (resolvedRoom != null && healthScoreService != null) {
            healthScoreService.syncRoomHealthScore(resolvedRoom);
        }

        String tenantContact = tenant.getPhone() != null && !tenant.getPhone().isBlank()
                ? tenant.getPhone()
                : (tenant.getEmail() != null ? tenant.getEmail() : "");
        notifications.createNotification(tenant.getLandlord(), NotificationType.INCIDENT,
                "Có báo cáo sự cố mới",
                tenant.getFullName()
                        + (resolvedRoom != null ? " (Phòng " + resolvedRoom.getRoomCode() + ")" : "")
                        + (!tenantContact.isBlank() ? " • " + tenantContact : "")
                        + ": " + incident.getTitle(),
                incident.getId());
        return IncidentResponse.from(incident);
    }

    @Transactional
    public IncidentResponse supplement(User user, Long id, UpdateIncidentRequest request) {
        Incident incident = incidents.findForUpdate(id, tenantFor(user).getId())
                .orElseThrow(() -> new RuntimeException("Không tìm thấy sự cố"));
        if (incident.getStatus() == Incident.Status.DONE) {
            throw new RuntimeException("Sự cố đã hoàn tất");
        }
        boolean hasDescription = request.description() != null && !request.description().isBlank();
        if (!hasDescription && (request.imageUrl() == null ||
                (request.imageUrl().isBlank() && incident.getImageUrl() == null))) {
            throw new RuntimeException("Vui lòng nhập mô tả bổ sung hoặc cập nhật ảnh");
        }
        if (hasDescription) {
            String description = incident.getDescription() + "\n\n" + request.description().trim();
            if (description.length() > 12000) {
                throw new RuntimeException("Tổng nội dung mô tả tối đa 12000 ký tự");
            }
            incident.setDescription(description);
        }
        if (request.imageUrl() != null) {
            incident.setImageUrl(images.reference(request.imageUrl(), UploadedImage.Purpose.INCIDENT, user.getId()));
        }
        incidents.flush();
        return IncidentResponse.from(incident);
    }

    @Transactional(readOnly = true)
    public PageResponse<IncidentResponse> listForLandlord(User user, Incident.Status status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new RuntimeException("Trang phải từ 0 và kích thước từ 1 đến 100");
        }
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var result = status == null
                ? incidents.findByTenantLandlordId(user.getId(), pageable)
                : incidents.findByTenantLandlordIdAndStatus(user.getId(), status, pageable);
        return PageResponse.of(
                result.map(IncidentResponse::from).getContent(),
                page,
                size,
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public IncidentResponse getForLandlord(User user, Long id) {
        return incidents.findByIdAndTenantLandlordId(id, user.getId())
                .map(IncidentResponse::from)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy sự cố"));
    }

    @Transactional
    public IncidentResponse updateStatusForLandlord(User user, Long id, UpdateIncidentStatusRequest request) {
        Incident incident = incidents.findByIdAndTenantLandlordId(id, user.getId())
                .orElseThrow(() -> new RuntimeException("Không tìm thấy sự cố thuộc phạm vi quản lý của bạn"));

        incident.setStatus(request.status());
        if (request.landlordResponse() != null) {
            String trimmed = request.landlordResponse().trim();
            if (!trimmed.isEmpty()) {
                incident.setLandlordResponse(trimmed);
            }
        }
        if (request.status() == Incident.Status.DONE) {
            incident.setResolvedById(user.getId());
            incident.setResolvedByName(user.getFullName());
            incident.setResolvedAt(LocalDateTime.now());
        }
        incidents.saveAndFlush(incident);

        if (incident.getRoom() != null && healthScoreService != null) {
            healthScoreService.syncRoomHealthScore(incident.getRoom());
        }

        User tenantUser = incident.getTenant() != null ? incident.getTenant().getUser() : null;
        if (tenantUser != null) {
            String statusVi = switch (incident.getStatus()) {
                case RECEIVED -> "Đã tiếp nhận";
                case IN_PROGRESS -> "Đang xử lý";
                case DONE -> "Đã hoàn thành";
            };
            notifications.createNotification(
                    tenantUser,
                    NotificationType.INCIDENT,
                    "Cập nhật xử lý sự cố",
                    "Sự cố \"" + incident.getTitle() + "\" đã chuyển sang trạng thái: " + statusVi
                            + (incident.getLandlordResponse() != null ? " • " + incident.getLandlordResponse() : ""),
                    incident.getId()
            );
        }
        return IncidentResponse.from(incident);
    }

    private Room resolveTenantRoom(User user, Tenant tenant) {
        if (bookingRequestRepository != null && user != null) {
            Optional<BookingRequest> approved = bookingRequestRepository
                    .findFirstByTenantUserIdAndRequestTypeAndStatusOrderByUpdatedAtDesc(
                            user.getId(), BookingRequest.RequestType.BOOKING, BookingRequest.Status.APPROVED);
            if (approved.isPresent()) {
                return approved.get().getRoom();
            }
        }
        if (invoiceRepository != null) {
            Optional<Room> fromInvoice = invoiceRepository
                    .findByTenantIdOrderByBillingMonthDescCreatedAtDesc(tenant.getId())
                    .stream()
                    .findFirst()
                    .map(Invoice::getRoom);
            if (fromInvoice.isPresent()) {
                return fromInvoice.get();
            }
        }
        if (roomRepository != null && tenant.getProperty() != null) {
            List<Room> occupiedRooms = roomRepository.findByPropertyIdAndStatusInOrderByRoomCodeAsc(
                    tenant.getProperty().getId(),
                    List.of(RoomStatus.OCCUPIED, RoomStatus.EXPIRING_SOON, RoomStatus.NEEDS_ATTENTION)
            );
            if (!occupiedRooms.isEmpty()) {
                return occupiedRooms.get(0);
            }
        }
        return null;
    }

    private Optional<Tenant> optionalTenantFor(User user) {
        return tenants.findByUserId(user.getId())
                .or(() -> tenants.findFirstByEmailIgnoreCaseOrPhone(user.getEmail(), user.getPhone()))
                .or(() -> user.getPhone() != null && !user.getPhone().isBlank()
                        ? tenants.findFirstByPhoneIn(
                                com.roomcare.backend.util.PhoneNumberUtils.lookupVariants(user.getPhone()))
                        : Optional.empty());
    }

    private Tenant tenantFor(User user) {
        return optionalTenantFor(user)
                .orElseThrow(() -> new RuntimeException("Tài khoản chưa được liên kết với người thuê"));
    }
}
