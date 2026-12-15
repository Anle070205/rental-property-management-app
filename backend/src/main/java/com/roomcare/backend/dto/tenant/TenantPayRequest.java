package com.roomcare.backend.dto.tenant;

import java.math.BigDecimal;

public record TenantPayRequest(
        BigDecimal amount,
        String method,
        String transferNote,
        String proofUrl,
        Boolean simulateError
) {}
