package com.krikbuzzlive.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Admin admin = new Admin();
    private Groq groq = new Groq();
    private Simulator simulator = new Simulator();
    private Cors cors = new Cors();
    private Chat chat = new Chat();

    public Jwt getJwt() { return jwt; }
    public void setJwt(Jwt jwt) { this.jwt = jwt; }
    public Admin getAdmin() { return admin; }
    public void setAdmin(Admin admin) { this.admin = admin; }
    public Groq getGroq() { return groq; }
    public void setGroq(Groq groq) { this.groq = groq; }
    public Simulator getSimulator() { return simulator; }
    public void setSimulator(Simulator simulator) { this.simulator = simulator; }
    public Cors getCors() { return cors; }
    public void setCors(Cors cors) { this.cors = cors; }
    public Chat getChat() { return chat; }
    public void setChat(Chat chat) { this.chat = chat; }

    public static class Jwt {
        private String secret = "";
        private long expirationMs = 86400000L;

        public String getSecret() { return secret; }
        public void setSecret(String secret) { this.secret = secret; }
        public long getExpirationMs() { return expirationMs; }
        public void setExpirationMs(long expirationMs) { this.expirationMs = expirationMs; }
    }

    public static class Admin {
        private String email = "";
        private String password = "";
        private String name = "Match Admin";

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }

    public static class Groq {
        private String apiKey = "";
        private String model = "openai/gpt-oss-20b";
        private String baseUrl = "https://api.groq.com/openai/v1";
        private int timeoutMs = 8000;
        private int maxRequestsPerMinute = 10;
        private int reservedInteractiveSlots = 2;
        private long commentaryMinIntervalMs = 15000L;
        private int maxRetries = 2;
        private long baseBackoffMs = 1000L;
        private long maxBackoffMs = 10000L;
        private long maxCooldownMs = 60000L;

        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public int getTimeoutMs() { return timeoutMs; }
        public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }
        public int getMaxRequestsPerMinute() { return maxRequestsPerMinute; }
        public void setMaxRequestsPerMinute(int maxRequestsPerMinute) { this.maxRequestsPerMinute = maxRequestsPerMinute; }
        public int getReservedInteractiveSlots() { return reservedInteractiveSlots; }
        public void setReservedInteractiveSlots(int reservedInteractiveSlots) { this.reservedInteractiveSlots = reservedInteractiveSlots; }
        public long getCommentaryMinIntervalMs() { return commentaryMinIntervalMs; }
        public void setCommentaryMinIntervalMs(long commentaryMinIntervalMs) { this.commentaryMinIntervalMs = commentaryMinIntervalMs; }
        public int getMaxRetries() { return maxRetries; }
        public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
        public long getBaseBackoffMs() { return baseBackoffMs; }
        public void setBaseBackoffMs(long baseBackoffMs) { this.baseBackoffMs = baseBackoffMs; }
        public long getMaxBackoffMs() { return maxBackoffMs; }
        public void setMaxBackoffMs(long maxBackoffMs) { this.maxBackoffMs = maxBackoffMs; }
        public long getMaxCooldownMs() { return maxCooldownMs; }
        public void setMaxCooldownMs(long maxCooldownMs) { this.maxCooldownMs = maxCooldownMs; }
        public boolean isConfigured() { return apiKey != null && !apiKey.isBlank(); }
    }

    public static class Simulator {
        private boolean enabled = true;
        private long intervalMs = 3000L;
        private long initialDelayMs = 8000L;
        private String defaultMatchId = "demo";
        private int oversLimit = 20;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public long getIntervalMs() { return intervalMs; }
        public void setIntervalMs(long intervalMs) { this.intervalMs = intervalMs; }
        public long getInitialDelayMs() { return initialDelayMs; }
        public void setInitialDelayMs(long initialDelayMs) { this.initialDelayMs = initialDelayMs; }
        public String getDefaultMatchId() { return defaultMatchId; }
        public void setDefaultMatchId(String defaultMatchId) { this.defaultMatchId = defaultMatchId; }
        public int getOversLimit() { return oversLimit; }
        public void setOversLimit(int oversLimit) { this.oversLimit = oversLimit; }
    }

    public static class Cors {
        private String allowedOrigins = "http://localhost:5173,http://127.0.0.1:5173";

        public String getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(String allowedOrigins) { this.allowedOrigins = allowedOrigins; }
    }

    public static class Chat {
        private int maxMessagesPerWindow = 5;
        private int windowSeconds = 10;
        private boolean moderationFailClosed = false;

        public int getMaxMessagesPerWindow() { return maxMessagesPerWindow; }
        public void setMaxMessagesPerWindow(int maxMessagesPerWindow) { this.maxMessagesPerWindow = maxMessagesPerWindow; }
        public int getWindowSeconds() { return windowSeconds; }
        public void setWindowSeconds(int windowSeconds) { this.windowSeconds = windowSeconds; }
        public boolean isModerationFailClosed() { return moderationFailClosed; }
        public void setModerationFailClosed(boolean moderationFailClosed) { this.moderationFailClosed = moderationFailClosed; }
    }
}
