package com.krikbuzzlive.exception;

import org.springframework.http.HttpStatus;

public class ModerationException extends ApiException {
    private final String reason;

    public ModerationException(String message, String reason) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "MODERATION_BLOCKED", message);
        this.reason = reason;
    }

    public String getReason() { return reason; }
}
