package com.roomcare.backend.dto.debt;

import java.util.List;

public record RemindDebtResponse(
        int notifiedCount,
        int skippedCount,
        List<String> notifiedTenants,
        String message
) {}
