package com.roomcare.backend.dto.contract;

import com.roomcare.backend.entity.ContractRenewalStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record RenewalRequestResponse(
        Long id,
        Long contractId,
        String contractCode,
        Long tenantId,
        String tenantName,
        Long landlordId,
        String landlordName,
        String propertyName,
        String roomCode,
        LocalDate sourceEndDate,
        ContractRenewalStatus status,
        String tenantMessage,
        String responseNote,
        Long renewalContractId,
        String renewalContractCode,
        LocalDate renewalStartDate,
        LocalDate renewalEndDate,
        LocalDateTime createdAt,
        LocalDateTime respondedAt
) {}
