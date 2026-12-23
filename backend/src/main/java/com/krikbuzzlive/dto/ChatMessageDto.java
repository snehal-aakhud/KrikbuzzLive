package com.krikbuzzlive.dto;

import com.krikbuzzlive.entity.ChatMessage;
import java.time.Instant;

public record ChatMessageDto(
    Long id,
    String matchId,
    Long userId,
    String userName,
    String userRole,
    String message,
    String moderationSource,
    Instant createdAt
) {
    public static ChatMessageDto from(ChatMessage m) {
        return new ChatMessageDto(
            m.getId(), m.getMatchId(), m.getUserId(), m.getUserName(),
            m.getUserRole(), m.getMessage(), m.getModerationSource(), m.getCreatedAt()
        );
    }
}
