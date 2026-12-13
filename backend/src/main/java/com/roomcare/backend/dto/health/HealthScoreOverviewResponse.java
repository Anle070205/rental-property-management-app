package com.roomcare.backend.dto.health;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HealthScoreOverviewResponse {
    private int averageScore;
    private int totalRooms;
    private int occupiedRoomsCount;
    private int vacantRoomsCount;
    private int maintenanceRoomsCount;
    private int goodRoomsCount;
    private int warningRoomsCount;
    private int riskRoomsCount;
    private String month;
    private String updatedAt;
    private String formulaSummary;
    private List<RoomHealthScoreResponse> roomScores = new ArrayList<>();

    public HealthScoreOverviewResponse(
            int averageScore,
            int totalRooms,
            int goodRoomsCount,
            int warningRoomsCount,
            int riskRoomsCount,
            String formulaSummary,
            List<RoomHealthScoreResponse> roomScores) {
        this(averageScore, totalRooms, roomScores != null ? roomScores.size() : totalRooms,
                0, 0, goodRoomsCount, warningRoomsCount, riskRoomsCount,
                null, null, formulaSummary, roomScores != null ? roomScores : new ArrayList<>());
    }
}
