package com.roomcare.backend.dto.debt;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DebtSummaryResponse {
    private BigDecimal totalDebtAmount;
    private int totalUnpaidInvoices;
    private int totalOverdueInvoices;
    private int roomsWithDebtCount;
    private BigDecimal overdueDebtAmount;
    private int overdueTenantCount;
    private BigDecimal currentMonthDebtAmount;
    private int currentMonthTenantCount;
    private BigDecimal collectedThisMonthAmount;
    private double collectionRatePercent;
    private List<RoomTenantDebtResponse> items = new ArrayList<>();

    public DebtSummaryResponse(
            BigDecimal totalDebtAmount,
            int totalUnpaidInvoices,
            int totalOverdueInvoices,
            int roomsWithDebtCount,
            List<RoomTenantDebtResponse> items) {
        this(totalDebtAmount, totalUnpaidInvoices, totalOverdueInvoices, roomsWithDebtCount,
                BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0.0,
                items != null ? items : new ArrayList<>());
    }
}
