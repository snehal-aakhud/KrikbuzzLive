package com.krikbuzzlive.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record SimulateRequest(
    @Min(value = 1, message = "Count must be at least 1")
    @Max(value = 20, message = "Count cannot exceed 20")
    Integer count
) {
    public int resolvedCount() {
        return count == null ? 1 : count;
    }
}
