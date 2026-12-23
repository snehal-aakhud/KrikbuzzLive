package com.krikbuzzlive.dto;

public record AuthResponse(
    String token,
    UserDto user
) {}
