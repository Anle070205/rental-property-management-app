package com.roomcare.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "uploaded_images", indexes = @Index(columnList = "created_at"))
@Getter
@NoArgsConstructor
public class UploadedImage {
    public enum Purpose { ROOM, INCIDENT, PAYMENT_PROOF, GUEST_FRONT, GUEST_BACK }

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false)
    private Long uploaderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Purpose purpose;

    @Column(nullable = false, length = 20)
    private String contentType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public UploadedImage(Long uploaderId, Purpose purpose, String contentType) {
        this.id = UUID.randomUUID().toString();
        this.uploaderId = uploaderId;
        this.purpose = purpose;
        this.contentType = contentType;
        this.createdAt = Instant.now();
    }

    public String url() {
        return "/api/images/" + id;
    }
}
