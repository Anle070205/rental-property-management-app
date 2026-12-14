package com.roomcare.backend.dto.contract;

import jakarta.validation.constraints.Size;

public record RenewalRequestCreate(@Size(max = 1000) String message) {}
