package com.roomcare.backend.dto.tenant;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TenantDashboardResponse(
        String fullName,
        String roomCode,
        BigDecimal amountDue,
        LocalDate dueDate,
        long unreadCount,
        String propertyName,
        LocalDate contractEndDate,
        Long latestInvoiceId,
        String latestInvoiceMonth,
        String latestInvoiceStatus,
        BigDecimal roomRent,
        BigDecimal utilityAndServiceAmount,
        BigDecimal previousDebt,
        BigDecimal totalDebt,
        int overdueInvoiceCount,
        List<String> recentUpdates
) {
    public TenantDashboardResponse(
            String fullName,
            String roomCode,
            BigDecimal amountDue,
            LocalDate dueDate,
            long unreadCount) {
        this(fullName, roomCode, amountDue, dueDate, unreadCount,
                null, null, null, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0, List.of());
    }
}
