package com.roomcare.backend.dto.debt;

import java.util.List;

public record RemindDebtRequest(
        List<Long> tenantIds,
        String customMessage
) {}
