package com.roomcare.backend;

import com.roomcare.backend.config.SecurityConfig;
import com.roomcare.backend.controller.ImageController;
import com.roomcare.backend.entity.*;
import com.roomcare.backend.entity.UploadedImage.Purpose;
import com.roomcare.backend.repository.UploadedImageRepository;
import com.roomcare.backend.repository.UserRepository;
import com.roomcare.backend.security.JwtUtil;
import com.roomcare.backend.service.ImageService;
import com.roomcare.backend.service.ImageStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ImageController.class)
@Import({SecurityConfig.class, ImageService.class, ImageStorage.class})
class ImageUploadTest {
    @TempDir static Path directory;
    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("roomcare.images.directory", () -> directory.toString());
    }

    @MockBean UploadedImageRepository images;
    @MockBean UserRepository users;
    @MockBean JwtUtil jwt;
    @Autowired MockMvc mvc;
    @Autowired ImageService service;
    @Autowired ImageStorage storage;

    private final User renter = user(1, Role.TENANT);
    private final User owner = user(2, Role.LANDLORD);

    private static User user(long id, Role role) {
        User user = new User();
        user.setRole(role);
        user.setId(id);
        return user;
    }

    private RequestPostProcessor as(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    private MockMultipartFile photo() throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(30, 20, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return new MockMultipartFile("file", "../../wrong.jpg", "image/jpeg", bytes.toByteArray());
    }

    private UploadedImage stored(Purpose purpose) throws IOException {
        var image = storage.store(photo(), purpose == Purpose.ROOM ? owner.getId() : renter.getId(), purpose);
        when(images.findById(image.getId())).thenReturn(Optional.of(image));
        when(images.lockById(image.getId())).thenReturn(Optional.of(image));
        return image;
    }

    @Test
    void multipartRequiresLoginRoleAndRealPixels() throws Exception {
        mvc.perform(multipart("/api/images").file(photo()).param("purpose", "ROOM"))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/images").file(photo()).with(as(renter)))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/images").param("purpose", "INCIDENT").with(as(renter)))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/images").file(photo()).param("purpose", "UNKNOWN").with(as(renter)))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/images").file(photo()).param("purpose", "ROOM").with(as(renter)))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/images").file(photo()).param("purpose", "GUEST_FRONT").with(as(owner)))
                .andExpect(status().isForbidden());
        for (byte[] data : List.of(new byte[0], "<script>".getBytes(), new byte[8 * 1024 * 1024 + 1])) {
            mvc.perform(multipart("/api/images").file(new MockMultipartFile("file", "ok.jpg", "image/jpeg", data))
                            .param("purpose", "INCIDENT").with(as(renter)))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(images);
        mvc.perform(multipart("/api/images").file(photo()).param("purpose", "INCIDENT").with(as(renter)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.matchesPattern("/api/images/[0-9a-f-]{36}")));
        var capture = org.mockito.ArgumentCaptor.forClass(UploadedImage.class);
        verify(images).saveAndFlush(capture.capture());
        UploadedImage image = capture.getValue();
        assertEquals("image/png", image.getContentType());
        assertTrue(Files.isRegularFile(directory.resolve(image.getId())));
    }

    @Test
    void referencesRequireOwnerAndPurposeAndNeverAcceptDevicePaths() throws Exception {
        var front = stored(Purpose.GUEST_FRONT);
        assertEquals(front.url(), service.reference(front.url(), Purpose.GUEST_FRONT, renter.getId()));
        assertThrows(IllegalArgumentException.class, () -> service.reference(front.url(), Purpose.GUEST_BACK, renter.getId()));
        assertThrows(IllegalArgumentException.class, () -> service.reference(front.url(), Purpose.GUEST_FRONT, 3L));
        for (Purpose purpose : Purpose.values()) {
            for (String invalid : List.of("content://photo/123", "file:///tmp/a.jpg", "/api/images/../secret")) {
                assertThrows(IllegalArgumentException.class, () -> service.reference(invalid, purpose, renter.getId()));
            }
        }
        assertNull(service.reference("", Purpose.ROOM, owner.getId()));
        assertEquals("https://example.org/a.jpg", service.reference("https://example.org/a.jpg", Purpose.ROOM, owner.getId()));
    }

    @Test
    void downloadChecksCurrentRecordForEachPrivatePurpose() throws Exception {
        Tenant tenant = new Tenant();
        tenant.setUser(renter);
        tenant.setLandlord(owner);
        Invoice invoice = new Invoice();
        invoice.setTenant(tenant);
        invoice.setLandlord(owner);
        invoice.setStatus(InvoiceStatus.UNPAID);
        Incident incident = new Incident();
        incident.setTenant(tenant);
        GuestStay stay = new GuestStay();
        stay.setTenant(tenant);
        stay.setLandlord(owner);
        for (Purpose purpose : List.of(Purpose.INCIDENT, Purpose.GUEST_FRONT, Purpose.GUEST_BACK, Purpose.PAYMENT_PROOF)) {
            var image = stored(purpose);
            String url = image.url();
            mvc.perform(get(url)).andExpect(status().isUnauthorized());
            mvc.perform(get(url).with(as(renter))).andExpect(status().isNotFound());
            switch (purpose) {
                case INCIDENT -> when(images.incidents(url)).thenReturn(List.of(incident));
                case PAYMENT_PROOF -> when(images.invoices(url)).thenReturn(List.of(invoice));
                default -> when(images.stays(url)).thenReturn(List.of(stay));
            }
            for (User allowed : List.of(renter, owner)) {
                mvc.perform(get(url).with(as(allowed))).andExpect(status().isOk())
                        .andExpect(content().contentType("image/png"))
                        .andExpect(header().string("Cache-Control", "no-store"));
            }
            for (User denied : List.of(user(3, Role.TENANT), user(4, Role.LANDLORD), user(5, Role.ADMIN))) {
                mvc.perform(get(url).with(as(denied))).andExpect(status().isNotFound());
            }
            if (purpose == Purpose.PAYMENT_PROOF) {
                invoice.setStatus(InvoiceStatus.CANCELLED);
                assertTrue(service.download(renter, image.getId()).isEmpty());
            }
        }
    }

    @Test
    void marketplaceShowsOnlyAttachedRoomImagesAndCleanupRechecksLinks() throws Exception {
        var room = stored(Purpose.ROOM);
        var unused = stored(Purpose.INCIDENT);
        assertTrue(service.download(renter, room.getId()).isEmpty());
        when(images.rooms(room.url())).thenReturn(List.of(new Room()));
        assertTrue(service.download(renter, room.getId()).isPresent());
        when(images.orphanIds(any(), any())).thenReturn(List.of(room.getId(), unused.getId()));
        when(images.countUnreferenced(room.getId())).thenReturn(0L);
        when(images.countUnreferenced(unused.getId())).thenReturn(1L);
        service.removeOrphans();
        assertNotNull(storage.read(room));
        assertNull(storage.read(unused));
        verify(images).delete(unused);
        verify(images, never()).delete(room);
    }
}
