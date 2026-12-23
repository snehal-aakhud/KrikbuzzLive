package com.krikbuzzlive.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AskRequest(
    @NotBlank(message = "Question is required")
    @Size(min = 2, max = 300, message = "Question must be between 2 and 300 characters")
    String question
) {}
