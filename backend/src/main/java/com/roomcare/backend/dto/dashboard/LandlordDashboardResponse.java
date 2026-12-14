package com.roomcare.backend.dto.dashboard;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LandlordDashboardResponse {
    private int totalProperties;
    private int totalRooms;
    private int occupiedRooms;
    private int vacantRooms;
    private int maintenanceRooms;
    private int expiringSoonRooms;
    private int issueRooms;
    private double occupancyRate;
    private BigDecimal totalRevenue;
    private BigDecimal collectedAmount;
    private BigDecimal uncollectedAmount;
    private BigDecimal totalDebt;
    private double collectionRate;
    private int averageHealthScore;
    private int overdueInvoiceCount;
    private int lowHealthScoreRooms;
    private int pendingBookingCount;
    private List<MonthlyRevenueResponse> monthlyRevenues = new ArrayList<>();
    private List<AttentionItemResponse> expiringContracts = new ArrayList<>();
    private List<AttentionItemResponse> attentionRooms = new ArrayList<>();

    public LandlordDashboardResponse(
            int totalProperties,
            int totalRooms,
            int occupiedRooms,
            int vacantRooms,
            int expiringSoonRooms,
            int issueRooms,
            BigDecimal totalRevenue,
            BigDecimal collectedAmount,
            BigDecimal uncollectedAmount,
            double collectionRate,
            int averageHealthScore,
            int pendingBookingCount,
            List<MonthlyRevenueResponse> monthlyRevenues,
            List<AttentionItemResponse> expiringContracts,
            List<AttentionItemResponse> attentionRooms) {
        this(totalProperties, totalRooms, occupiedRooms, vacantRooms, 0,
                expiringSoonRooms, issueRooms,
                totalRooms > 0 ? Math.round((occupiedRooms * 1000.0) / totalRooms) / 10.0 : 0.0,
                totalRevenue, collectedAmount, uncollectedAmount, uncollectedAmount,
                collectionRate, averageHealthScore, 0, 0, pendingBookingCount,
                monthlyRevenues, expiringContracts, attentionRooms);
    }
}
