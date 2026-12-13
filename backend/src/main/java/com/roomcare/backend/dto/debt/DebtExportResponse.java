package com.roomcare.backend.dto.debt;

public record DebtExportResponse(
        String filename,
        String csvContent,
        String generatedAt
) {}
