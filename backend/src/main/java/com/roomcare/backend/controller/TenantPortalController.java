package com.roomcare.backend.controller;

import com.roomcare.backend.dto.ApiResponse;
import com.roomcare.backend.dto.PageResponse;
import com.roomcare.backend.dto.tenant.MyContractResponse;
import com.roomcare.backend.dto.tenant.MyRoomResponse;
import com.roomcare.backend.dto.tenant.SubmitPaymentProofRequest;
import com.roomcare.backend.dto.tenant.TenantDashboardResponse;
import com.roomcare.backend.dto.tenant.TenantDebtResponse;
import com.roomcare.backend.dto.tenant.TenantInvoiceResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentInfoResponse;
import com.roomcare.backend.dto.tenant.TenantPaymentResponse;
import com.roomcare.backend.dto.utility.UtilityRecordResponse;
import java.util.List;
import com.roomcare.backend.entity.User;
import com.roomcare.backend.service.TenantPortalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tenant")
@RequiredArgsConstructor
public class TenantPortalController {
    private final TenantPortalService service;

    @GetMapping("/invoices")
    public ApiResponse<PageResponse<TenantInvoiceResponse>> invoices(
            @AuthenticationPrincipal User user, @RequestParam(required = false) String month,
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.invoices(user, month, status, page, size));
    }

    @GetMapping("/invoices/{id}")
    public ResponseEntity<ApiResponse<TenantInvoiceResponse>> invoice(@AuthenticationPrincipal User user,
                                                                     @PathVariable Long id) {
        return service.invoice(user, id).map(value -> ResponseEntity.ok(ApiResponse.success(value)))
                .orElseGet(() -> ResponseEntity.status(404).body(ApiResponse.error("Không tìm thấy hóa đơn")));
    }

    @GetMapping("/invoices/{id}/payment-info")
    public ResponseEntity<ApiResponse<TenantPaymentInfoResponse>> paymentInfo(
            @AuthenticationPrincipal User user, @PathVariable Long id) {
        return service.paymentInfo(user, id).map(value -> ResponseEntity.ok(ApiResponse.success(value)))
                .orElseGet(() -> ResponseEntity.status(404).body(ApiResponse.error("Chưa có thông tin thanh toán")));
    }

    @PostMapping("/invoices/{id}/payment-proof")
    public ResponseEntity<ApiResponse<TenantInvoiceResponse>> submitPaymentProof(
            @AuthenticationPrincipal User user,
            @PathVariable Long id,
            @Valid @RequestBody SubmitPaymentProofRequest request) {
        return service.submitPaymentProof(user, id, request)
                .map(value -> ResponseEntity.ok(ApiResponse.success(
                        "Đã gửi minh chứng chuyển khoản. Vui lòng chờ chủ nhà xác nhận thực thu.", value)))
                .orElseGet(() -> ResponseEntity.status(404).body(ApiResponse.error("Không tìm thấy hóa đơn")));
    }

    @GetMapping("/payments")
    public ApiResponse<PageResponse<TenantPaymentResponse>> payments(
            @AuthenticationPrincipal User user, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.payments(user, page, size));
    }

    @GetMapping("/my-contract")
    public ApiResponse<MyContractResponse> contract(@AuthenticationPrincipal User user) {
        return ApiResponse.success(service.contract(user));
    }

    @PostMapping("/contracts/{id}/renewal-requests")
    public ResponseEntity<ApiResponse<Void>> requestRenewal(@AuthenticationPrincipal User user,
                                                            @PathVariable Long id) {
        if (!service.requestRenewal(user, id)) {
            return ResponseEntity.status(404).body(ApiResponse.error("Chưa có hợp đồng có thể gia hạn"));
        }
        return ResponseEntity.ok(ApiResponse.success("Đã gửi yêu cầu gia hạn"));
    }

    @GetMapping("/my-room")
    public ApiResponse<MyRoomResponse> room(@AuthenticationPrincipal User user) {
        return ApiResponse.success(service.room(user));
    }

    @GetMapping("/dashboard")
    public ApiResponse<TenantDashboardResponse> dashboard(@AuthenticationPrincipal User user) {
        return ApiResponse.success(service.dashboard(user));
    }

    @GetMapping("/debts")
    public ApiResponse<TenantDebtResponse> debts(@AuthenticationPrincipal User user) {
        return ApiResponse.success(service.debt(user));
    }

    @GetMapping("/utilities")
    public ApiResponse<List<UtilityRecordResponse>> utilities(@AuthenticationPrincipal User user) {
        return ApiResponse.success(service.utilities(user));
    }
}
