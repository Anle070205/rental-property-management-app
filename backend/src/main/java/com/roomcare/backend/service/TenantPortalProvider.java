package com.roomcare.backend.service;

import com.roomcare.backend.dto.tenant.MyContractResponse;
import com.roomcare.backend.dto.tenant.MyRoomResponse;
import com.roomcare.backend.dto.tenant.SubmitPaymentProofRequest;
import com.roomcare.backend.dto.tenant.TenantDebtResponse;
import com.roomcare.backend.dto.tenant.TenantInvoiceResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentInfoResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentResponse;
import com.roomcare.backend.dto.utility.UtilityRecordResponse;
import com.roomcare.backend.entity.Tenant;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Implement this interface with queries scoped to the authenticated tenant. */
public interface TenantPortalProvider {
    record AmountDue(BigDecimal amount, LocalDate dueDate) {}

    default Optional<String> activeRoomCode(Tenant tenant) {
        return room(tenant).map(MyRoomResponse::roomCode);
    }

    default Optional<MyRoomResponse> room(Tenant tenant) {
        return Optional.empty();
    }

    default Optional<MyContractResponse> contract(Tenant tenant) {
        return Optional.empty();
    }

    /** Store a renewal request only if the contract belongs to the tenant and is eligible. */
    default boolean requestRenewal(Tenant tenant, Long contractId) {
        return false;
    }

    default Page<TenantInvoiceResponse> invoices(Tenant tenant, String month, String status, Pageable pageable) {
        return Page.empty(pageable);
    }

    default Optional<TenantInvoiceResponse> invoice(Tenant tenant, Long invoiceId) {
        return Optional.empty();
    }

    /** Supply the bank's transfer QR payload for an unpaid invoice owned by the tenant. */
    default Optional<TenantPaymentInfoResponse> paymentInfo(Tenant tenant, Long invoiceId) {
        return Optional.empty();
    }

    default Page<TenantPaymentResponse> payments(Tenant tenant, Pageable pageable) {
        return Page.empty(pageable);
    }

    default Optional<AmountDue> amountDue(Tenant tenant) {
        return Optional.empty();
    }

    default Optional<TenantInvoiceResponse> submitPaymentProof(
            Tenant tenant,
            Long invoiceId,
            SubmitPaymentProofRequest request) {
        return Optional.empty();
    }

    default Optional<TenantDebtResponse> debt(Tenant tenant) {
        return Optional.empty();
    }

    default List<UtilityRecordResponse> utilities(Tenant tenant) {
        return List.of();
    }
}
