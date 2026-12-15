package com.roomcare.backend.dto.tenant;

import com.roomcare.backend.dto.debt.DebtHistoryItemResponse;

import java.math.BigDecimal;
import java.util.List;

public record TenantDebtResponse(
        BigDecimal totalDebt,
        int overdueInvoiceCount,
        long maxDaysOverdue,
        BigDecimal roomRentDebt,
        BigDecimal utilityServiceDebt,
        BigDecimal previousDebt,
        List<TenantInvoiceResponse> unpaidInvoices,
        List<DebtHistoryItemResponse> history
) {}
