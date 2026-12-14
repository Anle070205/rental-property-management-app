package com.roomcare.backend.controller;

import com.roomcare.backend.dto.ApiResponse;
import com.roomcare.backend.dto.contract.RenewalRequestCreate;
import com.roomcare.backend.dto.contract.RenewalRequestDecision;
import com.roomcare.backend.dto.contract.RenewalRequestResponse;
import com.roomcare.backend.entity.User;
import com.roomcare.backend.service.ContractRenewalService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ContractRenewalController {
    private final ContractRenewalService renewals;

    @PostMapping("/tenant/contracts/{contractId}/renewal-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RenewalRequestResponse> request(
            @AuthenticationPrincipal User tenant,
            @PathVariable Long contractId,
            @RequestHeader("Idempotency-Key") String requestKey,
            @Valid @RequestBody(required = false) RenewalRequestCreate body) {
        return ApiResponse.success("ÄÃ£ gá»­i yÃªu cáº§u gia háº¡n", renewals.request(tenant, contractId, requestKey, body));
    }

    @GetMapping("/tenant/contract-renewal-requests")
    public ApiResponse<List<RenewalRequestResponse>> tenantRequests(@AuthenticationPrincipal User tenant) {
        return ApiResponse.success(renewals.forTenant(tenant));
    }

    @GetMapping("/landlord/contract-renewal-requests")
    public ApiResponse<List<RenewalRequestResponse>> landlordRequests(@AuthenticationPrincipal User landlord) {
        return ApiResponse.success(renewals.forLandlord(landlord));
    }

    @PutMapping("/landlord/contract-renewal-requests/{requestId}")
    public ApiResponse<RenewalRequestResponse> decide(
            @AuthenticationPrincipal User landlord,
            @PathVariable Long requestId,
            @Valid @RequestBody RenewalRequestDecision decision) {
        return ApiResponse.success("ÄÃ£ cáº­p nháº­t yÃªu cáº§u gia háº¡n", renewals.decide(landlord, requestId, decision));
    }
}
