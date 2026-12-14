package com.roomcare.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "contract_renewal_requests", indexes = {
        @Index(name = "idx_renewal_landlord_status_created", columnList = "landlord_id,status,created_at"),
        @Index(name = "idx_renewal_tenant_created", columnList = "tenant_id,created_at")
})
@Getter
@Setter
@NoArgsConstructor
public class ContractRenewalRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contract_id", nullable = false)
    private Contract contract;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "landlord_id", nullable = false)
    private User landlord;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContractRenewalStatus status = ContractRenewalStatus.PENDING;

    @Column(name = "request_key", nullable = false, unique = true, length = 36)
    private String requestKey;

    /** Non-null only while pending; a unique key makes duplicate pending rows impossible. */
    @Column(name = "pending_contract_id", unique = true)
    private Long pendingContractId;

    @Column(name = "tenant_message", length = 1000)
    private String tenantMessage;

    @Column(name = "response_note", length = 1000)
    private String responseNote;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "renewal_contract_id", unique = true)
    private Contract renewalContract;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;
}
