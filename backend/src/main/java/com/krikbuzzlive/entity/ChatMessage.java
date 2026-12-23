package com.krikbuzzlive.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "chat_messages", indexes = {
    @Index(name = "idx_chat_match_created", columnList = "match_id, created_at DESC")
})
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 50)
    private String matchId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "user_name", nullable = false, length = 100)
    private String userName;

    @Column(name = "user_role", nullable = false, length = 20)
    private String userRole;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(name = "moderation_source", nullable = false, length = 32)
    private String moderationSource;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public ChatMessage() {}

    public ChatMessage(String matchId, Long userId, String userName, String userRole, String message, String moderationSource) {
        this.matchId = matchId;
        this.userId = userId;
        this.userName = userName;
        this.userRole = userRole;
        this.message = message;
        this.moderationSource = moderationSource;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public Long getUserId() { return userId; }
    public String getUserName() { return userName; }
    public String getUserRole() { return userRole; }
    public String getMessage() { return message; }
    public String getModerationSource() { return moderationSource; }
    public Instant getCreatedAt() { return createdAt; }
}
