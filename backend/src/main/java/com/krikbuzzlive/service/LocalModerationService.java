package com.krikbuzzlive.service;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class LocalModerationService {

    private static final List<Pattern> BLOCKED_PATTERNS = List.of(
        Pattern.compile("\\b(idiot|moron|stupid\\s+loser|bastard|asshole|bullshit|shithead|fuck\\w*|bitch\\w*|cunt|dickhead|slut|whore|retard\\w*)\\b", Pattern.CASE_INSENSITIVE),
        Pattern.compile("\\b(kill\\s+yourself|kys|go\\s+die|i\\s+will\\s+kill|murder\\s+you|bomb\\s+the)\\b", Pattern.CASE_INSENSITIVE),
        Pattern.compile("\\b(scam\\s+link|free\\s+crypto|click\\s+here\\s+to\\s+win|nigger\\w*|faggot\\w*)\\b", Pattern.CASE_INSENSITIVE)
    );

    public ModerationVerdict check(String message) {
        if (message == null || message.isBlank()) {
            return new ModerationVerdict(false, "Message cannot be empty.", "LOCAL_FALLBACK");
        }
        String normalized = message.toLowerCase(Locale.ROOT);
        for (Pattern pattern : BLOCKED_PATTERNS) {
            if (pattern.matcher(normalized).find()) {
                return new ModerationVerdict(false, "Message contains abusive, hateful, or harmful language.", "LOCAL_FALLBACK");
            }
        }
        return new ModerationVerdict(true, null, "LOCAL_FALLBACK");
    }

    public record ModerationVerdict(boolean allowed, String reason, String source) {}
}
