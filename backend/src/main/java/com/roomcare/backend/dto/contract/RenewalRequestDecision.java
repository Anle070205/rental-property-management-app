package com.roomcare.backend.dto.contract;

import com.roomcare.backend.entity.ContractRenewalStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RenewalRequestDecision(
        @NotNull ContractRenewalStatus status,
        @Size(max = 1000) String responseNote
) {}
