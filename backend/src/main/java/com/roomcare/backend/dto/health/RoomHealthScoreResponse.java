package com.roomcare.backend.dto.health;

import com.roomcare.backend.entity.RoomStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RoomHealthScoreResponse {
    private Long roomId;
    private String roomCode;
    private Long propertyId;
    private String propertyName;
    private RoomStatus roomStatus;
    private String tenantName;
    private int totalScore;
    private String ratingLevel; // GOOD | WARNING | RISK
    private String ratingLabel;
    private String trend;       // UP | STABLE | DOWN
    private int scoreDelta;
    private String updatedAt;
    private List<HealthFactorResponse> factors = new ArrayList<>();
    private List<HealthFactorResponse> summaryFactors = new ArrayList<>();
    private List<HealthTrendPointResponse> monthlyTrend = new ArrayList<>();
    private List<HealthActionResponse> suggestedActions = new ArrayList<>();
    private List<String> reasonsForDeduction = new ArrayList<>();
    private List<String> recommendations = new ArrayList<>();
    private String formulaNote;

    public RoomHealthScoreResponse(
            Long roomId,
            String roomCode,
            Long propertyId,
            String propertyName,
            RoomStatus roomStatus,
            String tenantName,
            int totalScore,
            String ratingLevel,
            String ratingLabel,
            String trend,
            int scoreDelta,
            List<HealthFactorResponse> factors,
            List<String> reasonsForDeduction,
            List<String> recommendations,
            String formulaNote) {
        this(roomId, roomCode, propertyId, propertyName, roomStatus, tenantName,
                totalScore, ratingLevel, ratingLabel, trend, scoreDelta, null,
                factors != null ? factors : new ArrayList<>(),
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                reasonsForDeduction != null ? reasonsForDeduction : new ArrayList<>(),
                recommendations != null ? recommendations : new ArrayList<>(),
                formulaNote);
    }
}
