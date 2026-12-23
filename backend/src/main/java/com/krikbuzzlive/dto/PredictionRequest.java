package com.krikbuzzlive.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record PredictionRequest(
    Integer overNumber,

    @NotBlank(message = "Prediction bucket is required")
    @Pattern(regexp = "^(0-5|6-10|11\\+)$", message = "Bucket must be one of: 0-5, 6-10, 11+")
    String bucket
) {}
