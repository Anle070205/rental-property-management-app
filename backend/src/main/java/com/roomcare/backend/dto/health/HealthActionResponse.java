package com.roomcare.backend.dto.health;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HealthActionResponse {
    private String title;
    private String subtitle;
    private String actionType; // REMIND_PAYMENT | HANDLE_INCIDENT | RENEW_CONTRACT | RECORD_UTILITY
}
