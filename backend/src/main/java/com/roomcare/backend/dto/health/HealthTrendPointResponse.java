package com.roomcare.backend.dto.health;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HealthTrendPointResponse {
    private String billingMonth;
    private String label;
    private int score;
}
