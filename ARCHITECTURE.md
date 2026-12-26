# KRIKBUZZ LIVE — Technical Architecture

> Detailed technical architecture of the **implemented** KRIKBUZZ LIVE system, grounded strictly in the repository's Spring Boot 3.4.2 backend, React 18 frontend, Flyway PostgreSQL schema, WebSocket broadcaster, and Groq AI pipeline.

---

## 1. High-Level System Architecture

```mermaid
flowchart TB
    subgraph Client["Client Tier (Vercel CDN)"]
        SPA["React 18 + Vite + Tailwind SPA<br/>DashboardPage / MatchesPage"]
        Hook["useMatchStream Hook<br/>REST Hydration + WS Reconnect"]
        API["Axios Client (lib/api.js)<br/>Bearer JWT Interceptor"]
    end

    subgraph Backend["Application Tier (Render Docker Container • Java 22 + Spring Boot 3.4.2)"]
        Sec["SecurityFilterChain<br/>Stateless HS256 JWT + CORS"]
        Ctrl["REST Controllers<br/>Auth, Match, Prediction, Chat, Ask, Health"]
        Sched["MatchSimulationScheduler<br/>@Scheduled 3000ms + AtomicBoolean"]
        Sim["MatchSimulationService<br/>PESSIMISTIC_WRITE + Cricket Rules"]
        Stats["MatchStatsService<br/>SQL GROUP BY Aggregator"]
        Pred["PredictionService<br/>Over Lock + Once-Only Scoring"]
        Chat["ChatService + ChatRateLimiter<br/>5 msgs / 10s"]
        WSHandler["MatchWebSocketHandler<br/>/ws?matchId=demo&since=seq"]
        Broadcaster["MatchWebSocketBroadcaster<br/>Replay + LiveBuffer + FIFO + GapHeal"]
        AI["GroqAiService + GroqRateLimiter<br/>+ MatchQueryAiService + LocalModerationService"]
    end

    subgraph Data["Persistence & External Services"]
        PG[("Neon PostgreSQL<br/>Flyway V1__init.sql (7 Tables)")]
        Groq["Groq Cloud API<br/>openai/gpt-oss-20b"]
    end

    SPA --> Hook
    SPA --> API
    API -->|HTTPS + JWT| Sec --> Ctrl
    Hook <-->|WSS /ws| WSHandler --> Broadcaster
    Sched --> Sim
    Ctrl --> Sim
    Ctrl --> Stats
    Ctrl --> Pred
    Ctrl --> Chat
    Ctrl --> AI
    Sim -->|afterCommit| Broadcaster
    Sim -->|afterCommit @Async| AI
    Chat -->|afterCommit| Broadcaster
    Pred --> Broadcaster
    Sim --> PG
    Stats --> PG
    Pred --> PG
    Chat --> PG
    Broadcaster -->|Replay & GapHeal| PG
    AI -->|HTTPS| Groq
```

---

## 2. Frontend Architecture

```mermaid
flowchart TD
    Main["main.jsx"] --> App["App.jsx (AuthProvider + BrowserRouter)"]
    App --> Dash["/ & /matches/:id -> DashboardPage"]
    App --> List["/matches -> MatchesPage"]
    App --> Login["/login -> LoginPage"]
    App --> Signup["/signup -> SignupPage"]

    Dash --> Stream["useMatchStream(matchId)<br/>Hydrate REST + WS /ws"]
    Dash --> Nav["Navbar (Nav tabs, Mobile drawer, WS/AI badges, Admin Bowl Ball)"]
    Dash --> Board["LiveScoreboard (Score, CRR/RRR, Target, Over pills)"]
    Dash --> Tabs["Match Tabs (Overview, Scorecard, Ball-by-ball, Predictions, AI, Chat)"]
    Dash --> Feed["CommentaryFeed (Ball-by-ball + AI badge)"]
    Dash --> Ask["AskMatchPanel (AI Match Centre • POST /ask)"]
    Dash --> Card["ScorecardPanel (Batting & Bowling tables)"]
    Dash --> Predict["PredictionPanel (0-5, 6-10, 11+)"]
    Dash --> LB["LeaderboardPanel (Top-3 Podium + Ranked fans)"]
    Dash --> Chat["FanChatPanel (Moderated live chat)"]
    Dash --> Modal["AuthModal (Login / Signup)"]
    Dash --> Toast["Toast (Prediction & Over notifications)"]
```

---

## 3. Backend Layered Architecture

1. **Web / Transport Layer (`controller/*`, `websocket/*`, `security/*`)**:
   - 6 REST controllers (`AuthController`, `MatchController`, `PredictionController`, `ChatController`, `AskController`, `HealthController`).
   - Raw WebSocket endpoint `/ws` handled by `MatchHandshakeInterceptor` and `MatchWebSocketHandler`.
   - `GlobalExceptionHandler` normalizes errors (`ApiException`, `ModerationException` → `422`, `RateLimitException` → `429` + `Retry-After`, validation → `400`).
2. **Service / Domain Layer (`service/*`)**:
   - `MatchSimulationScheduler` & `MatchSimulationService`: Continuous T20 match engine.
   - `MatchStatsService`: Authoritative SQL `GROUP BY` statistics engine.
   - `MatchWebSocketBroadcaster`: Race-safe replay, buffering, FIFO drain, and gap-healing hub.
   - `PredictionService`: Row-locked prediction submission and once-only over scoring.
   - `ChatService` & `ChatRateLimiter`: Rate-limited, moderated, post-commit chat.
   - `GroqAiService`, `GroqRateLimiter`, `LocalModerationService`, `MatchQueryAiService`: Priority-throttled LLM integration with SQL/template fallbacks.
3. **Persistence Layer (`repository/*`, `entity/*`)**:
   - 7 JPA entities backed by Spring Data JPA repositories and Flyway-managed PostgreSQL tables (`ddl-auto: validate`).

---

## 4. Authentication & JWT Flow

```mermaid
sequenceDiagram
    actor User
    participant FE as React AuthContext
    participant Sec as SecurityConfig / JwtFilter
    participant Auth as AuthService
    participant DB as PostgreSQL (users)

    User->>FE: Submit Signup / Login
    FE->>Auth: POST /api/auth/signup or /login
    alt Signup
        Auth->>DB: Check existsByEmailIgnoreCase
        Auth->>Auth: BCryptPasswordEncoder(10).encode(password)
        Auth->>DB: Save User with Role.FAN (always FAN)
    else Login
        Auth->>Auth: AuthenticationManager.authenticate()
        Auth->>DB: Load User by email
    end
    Auth->>Auth: JwtService.generateToken(user) [HS256, uid, name, role]
    Auth-->>FE: 200/201 { token, user }
    FE->>FE: Store token & user in localStorage

    Note over FE,Sec: Subsequent Authenticated Requests
    FE->>Sec: Authorization: Bearer <token>
    Sec->>Sec: JwtAuthenticationFilter validates HS256 & expiry
    Sec->>DB: CustomUserDetailsService loads UserPrincipal
    Sec-->>Auth: SecurityContext populated
```

- `JwtService` requires a `JWT_SECRET` of at least 32 bytes outside the `test` profile and fails fast on startup if missing.

---

## 5. API Request Lifecycle

1. Incoming HTTP request hits `SecurityFilterChain`: CORS headers applied (`CORS_ALLOWED_ORIGINS`), stateless session policy enforced, `JwtAuthenticationFilter` parses `Bearer` token if present.
2. `@Valid` validates request DTOs (`SignupRequest`, `PredictionRequest`, `ChatRequest`, `AskRequest`); invalid payloads return `HTTP 400 VALIDATION_ERROR`.
3. Service method executes within `@Transactional` (with `readOnly = true` on read queries and `PESSIMISTIC_WRITE` on match state mutations).
4. Any WebSocket broadcast or async AI task is deferred via `TransactionSynchronizationManager.registerSynchronization(... afterCommit())` so clients never observe uncommitted data.

---

## 6. PostgreSQL Entity-Relationship Diagram

```mermaid
erDiagram
    USERS ||--o{ PREDICTIONS : places
    USERS ||--o{ CHAT_MESSAGES : sends
    MATCHES ||--o{ MATCH_PLAYERS : has
    MATCHES ||--o{ DELIVERIES : records
    MATCHES ||--o{ PREDICTIONS : receives
    MATCHES ||--o{ OVER_SCORING_LOG : logs
    MATCHES ||--o{ CHAT_MESSAGES : hosts

    USERS {
        bigserial id PK
        varchar email UK
        varchar name
        varchar password_hash
        varchar role
        timestamptz created_at
    }
    MATCHES {
        varchar id PK
        varchar title
        varchar status
        int cycle
        int innings
        int runs
        int wickets
        int legal_balls
        int last_seq
        bigint striker_id
        bigint non_striker_id
        bigint bowler_id
    }
    MATCH_PLAYERS {
        bigserial id PK
        varchar match_id FK
        varchar team_short
        varchar name
        varchar player_role
        int batting_order
    }
    DELIVERIES {
        bigserial id PK
        varchar match_id FK
        int seq
        int cycle
        int innings
        int over_number
        int ball_in_over
        bigint batter_id
        bigint bowler_id
        int runs_off_bat
        int extra_runs
        int total_runs
        varchar extra_type
        boolean is_legal
        boolean is_wicket
        text commentary
        varchar commentary_source
    }
    PREDICTIONS {
        bigserial id PK
        varchar match_id FK
        bigint user_id FK
        int cycle
        int innings
        int over_number
        varchar bucket
        int actual_runs
        int points
        boolean scored
    }
    OVER_SCORING_LOG {
        bigserial id PK
        varchar match_id FK
        int cycle
        int innings
        int over_number
        int actual_runs
        varchar actual_bucket
    }
    CHAT_MESSAGES {
        bigserial id PK
        varchar match_id FK
        bigint user_id FK
        varchar message
        varchar moderation_source
        timestamptz created_at
    }
```

---

## 7. Database Tables & Relationships

- **`users`**: Stores `FAN` and env-seeded `ADMIN` accounts.
- **`matches`**: Tracks live match state (`LIVE`, `INNINGS_BREAK`, `COMPLETED`), `cycle`, `innings`, `last_seq`, and active player pointers.
- **`match_players`**: 22 players per match (11 per team, ordered by `batting_order`).
- **`deliveries`**: Immutable append-only ball log with `UNIQUE(match_id, seq)` and `INDEX(match_id, cycle, innings, over_number)`.
- **`predictions`**: Fan predictions per `(match_id, user_id, cycle, innings, over_number)` with unique constraint preventing duplicate bets.
- **`over_scoring_log`**: Idempotency table with `UNIQUE(match_id, cycle, innings, over_number)` ensuring each over is scored once.
- **`chat_messages`**: Persisted fan chat indexed by `(match_id, created_at DESC)`.

---

## 8. Match Simulation Workflow

```mermaid
stateDiagram-v2
    [*] --> LIVE : DataSeeder seeds "demo" (Cycle 1, Inn 1)
    LIVE --> INNINGS_BREAK : 20 overs OR 10 wickets in Inn 1
    INNINGS_BREAK --> LIVE : Next 3s tick starts Inn 2 (target = runs + 1)
    LIVE --> COMPLETED : Runs >= target OR 20 overs OR 10 wickets in Inn 2
    COMPLETED --> LIVE : Next 3s tick increments cycle, resets stats to Inn 1
```

- `MatchSimulationScheduler.tickDemoMatch()` runs every `3000 ms` (`fixedRateString`) after an `8000 ms` initial delay, guarded by `AtomicBoolean tickInProgress`.

---

## 9. Ball Delivery Lifecycle

1. `MatchSimulationService.recordNextBall("demo")` acquires `PESSIMISTIC_WRITE` on `matches`.
2. Calls `prepareMatchIfTransitionNeeded(match)` if `INNINGS_BREAK` or `COMPLETED`.
3. Generates weighted `BallOutcome` via `SecureRandom` (`0`, `1`, `2`, `3`, `4`, `6`, `W`, `WD`, `NB`).
4. Increments `lastSeq`, updates `runs`, `extras`, `wides`/`noBalls`, `legalBalls` (only on legal balls), batter/bowler stats, strike rotation, and end-of-over bowler rotation.
5. Saves `Delivery` (`commentarySource = "PENDING"`) and `Match` via `saveAndFlush`.
6. If 6th legal ball completed the over, calls `predictionService.scoreCompletedOver(...)`.
7. Registers `TransactionSynchronization.afterCommit()` to broadcast `ball` (and `leaderboard` if scored) and trigger `groqAiService.generateAndPersistCommentaryAsync(matchId, seq)`.

---

## 10. Score Calculation & Persistence

`MatchStatsService` computes all scoreboard, scorecard, and Ask-the-Match statistics directly from `deliveries` scoped to `(matchId, cycle)`:
- `SUM(runs_off_bat)` for batter runs; `SUM(total_runs)` for innings total & bowler runs conceded.
- `is_legal = true` increments legal balls and bowler overs; `extra_type = 'NO_BALL'` increments batter balls faced without incrementing legal balls.
- `wicket_type != 'RUN_OUT'` credits bowler `wickets_taken`; all wickets increment team `wickets_fallen`.

---

## 11. WebSocket Connection Lifecycle

1. Client connects to `/ws?matchId=<id>&since=<seq>`.
2. `MatchHandshakeInterceptor` extracts `matchId` (default `"demo"`) and `since` (default `0`, clamped `>= 0`).
3. `MatchWebSocketHandler.afterConnectionEstablished` delegates to `MatchWebSocketBroadcaster.registerAndReplay(session, matchId, since)`.
4. Client sends `"ping"` every 25s; server responds `{"type":"pong"}`.
5. On close or transport error, `unregister(session)` cleans up queues and room membership.

---

## 12. Ball Broadcasting Flow

```mermaid
sequenceDiagram
    participant Sim as MatchSimulationService
    participant DB as PostgreSQL
    participant Broad as MatchWebSocketBroadcaster
    participant Exec as wsBroadcastExecutor
    participant WS as Connected Clients

    Sim->>DB: COMMIT Delivery (seq=N)
    Note over Sim,Broad: TransactionSynchronization.afterCommit()
    Sim->>Broad: broadcastBall(deliveryDto, matchDto)
    Broad->>Broad: Enqueue PendingBallEvent(seq=N) into client.inboundBalls
    Broad->>Exec: scheduleOutboundDrain(client)
    Exec->>Broad: drainClient(client) [sorted ASC, skip <= lastSentSeq]
    Broad->>WS: Send {"type":"ball","seq":N,"replayed":false,...}
```

---

## 13. Client Reconnection Flow

- In `useMatchStream.js`, `socket.onclose` sets `wsStatus = 'reconnecting'` and schedules `connectWs` with exponential backoff: `min(8000, 1000 * 1.5^attempt)` ms.
- Reconnect URL passes `since=${lastSeqRef.current}` so the server only replays deliveries newer than the last ball the client already rendered.

---

## 14. Missed-Ball Replay & Sequence Recovery

```mermaid
sequenceDiagram
    participant Client as Reconnecting Client (?since=10)
    participant Broad as MatchWebSocketBroadcaster
    participant DB as PostgreSQL

    Client->>Broad: Connect (/ws?matchId=demo&since=10)
    Broad->>Broad: Insert into rooms[matchId] with replaying=true
    Broad->>DB: Query deliveries WHERE seq > 10 (max 200)
    Note over Broad: Concurrent live ball #13 commits -> queued in inboundBalls
    Broad->>Client: Send #11, #12 (replayed=true, lastSentSeq=12)
    Broad->>Broad: Under client.lock: drain liveBuffer sorted ASC
    Broad->>Broad: Check fillGapIfNeeded(13): seq 13 == lastSentSeq+1
    Broad->>Client: Send #13 (lastSentSeq=13)
    Broad->>Broad: Set replaying = false
```

- If an out-of-order commit ever causes `event.seq > client.lastSentSeq + 1`, `fillGapIfNeeded` queries `deliveries` for `(lastSentSeq, targetSeq)` and transmits the missing rows in ascending `seq` order before sending `targetSeq`.

---

## 15. Prediction Submission & Scoring Workflow

1. **Submission (`POST /api/matches/{id}/predictions`)**:
   - Acquires `PESSIMISTIC_WRITE` on `matches`.
   - Rejects if `status != LIVE` (`409 INNINGS_NOT_OPEN`), invalid bucket (`400`), `targetOver < currentOver` or `deliveries` already exist in `targetOver` (`409 OVER_LOCKED`), or duplicate prediction (`409 DUPLICATE_PREDICTION`).
2. **Scoring (`PredictionService.scoreCompletedOver`)**:
   - Runs inside `recordNextBall` when `legal && legalBalls % 6 == 0`.
   - Checks `over_scoring_log` for `(matchId, cycle, innings, overNumber)`.
   - Sums `total_runs` for the over, maps to bucket (`0-5`, `6-10`, `11+`), awards **10** (exact), **3** (adjacent), or **0** points, and inserts into `over_scoring_log`.

---

## 16. Leaderboard Calculation

- `PredictionService.getLeaderboard(matchId)` aggregates all `scored = true` predictions for `matchId` by `userId`.
- Sorts entries by `totalPoints DESC`, tie-breaking by `exactHits DESC`, then `predictionsCount ASC`.
- Calculates `accuracyPercent = round(((exactHits + adjacentHits) * 100.0 / count) * 10.0) / 10.0`.
- Broadcasts updated leaderboard via WebSocket `type: "leaderboard"` after each scored over.

---

## 17. Fan Chat Workflow

1. Authenticated user sends `POST /api/matches/{id}/chat`.
2. `ChatRateLimiter` checks sliding 10-second window (max 5 messages → `429` + `Retry-After`).
3. `GroqAiService.moderateChatMessage` runs `LocalModerationService` regex guard, then Groq moderation (`HIGH` priority). Blocked messages throw `ModerationException` (`HTTP 422`).
4. Message is saved to `chat_messages` and broadcast via `MatchWebSocketBroadcaster.broadcastChat` in `afterCommit`.

---

## 18. AI Match Centre Architecture

```mermaid
flowchart TD
    Q["POST /api/matches/{id}/ask"] --> OOS{"Matches Out-of-Scope<br/>Pattern?"}
    OOS -->|Yes| Ref["Return Strict Refusal<br/>grounded=false"]
    OOS -->|No| SQL["MatchStatsService.compute()<br/>SQL GROUP BY on deliveries"]
    SQL --> Res["MatchQueryAiService.resolveFromSql()<br/>Authoritative VerifiedAnswer"]
    Res --> GroqCfg{"Groq Configured?"}
    GroqCfg -->|No| Fallback["Return Verified SQL Answer<br/>aiPowered=false"]
    GroqCfg -->|Yes| Call["GroqAiService.askGrounded()<br/>HIGH priority + sorted JSON snapshot"]
    Call --> Check{"passesFactCheck()<br/>Player & numbers match?"}
    Check -->|Yes| AiResp["Return LLM Answer<br/>grounded=true, aiPowered=true"]
    Check -->|No / Error / 429| Fallback
```

---

## 19. AI Prompt, Context Grounding & Fallback

- **Commentary**: `GroqAiService.generateAndPersistCommentaryAsync` (`@Async("aiTaskExecutor")`, `LOW` priority) sends exact ball facts (`overLabel`, `bowlerName`, `batterName`, `eventLabel`, `runsOffBat`, `extraRuns`, `scoreRuns/scoreWickets`) and enforces `<= 22 words`. Fallback: `buildTemplateCommentary(ball)`.
- **Ask the Match**: `MatchQueryAiService` builds a JSON snapshot containing `verifiedSqlAnswer`, `topScorerFullMatch`, `topScorerCurrentInnings`, `topWicketTakerFullMatch`, `fullMatchBattingRanked`, `currentInningsBattingRanked`, and `recentBalls`. `passesFactCheck` ensures every required anchor token (player name, exact run/wicket count) is preserved in Groq's response.
- **Moderation**: `LocalModerationService` always runs first; Groq moderation (`temperature = 0.0`, JSON output) runs second. If Groq is unavailable/rate-limited, `MODERATION_FAIL_CLOSED=false` falls back to `LOCAL_FALLBACK`.

---

## 20. Threading & Asynchronous Processing

- **Tomcat HTTP Pool**: `max: 25`, `min-spare: 2`, `max-connections: 200` (tuned for 512 MiB container).
- **Scheduler Pool**: Single-threaded (`spring.task.scheduling.pool.size: 1`) running `MatchSimulationScheduler` every 3s.
- **`aiTaskExecutor`**: `core=1, max=2, queue=50`, drops excess low-priority commentary tasks when saturated.
- **`wsBroadcastExecutor`**: `core=2, max=4, queue=200`, drains per-client WebSocket queues concurrently.

---

## 21. Concurrency & Duplicate Event Protection

- **Database Row Locking**: `MatchRepository.findByIdForUpdate` (`PESSIMISTIC_WRITE`) serializes concurrent `recordNextBall` and `placePrediction` calls on the same match.
- **Unique Constraints**: `uq_deliveries_match_seq`, `uq_predictions_user_over`, `uq_over_scoring_log` enforce uniqueness at the PostgreSQL level.
- **In-Memory Deduplication**: `GroqAiService.processedCommentaryKeys` (bounded `LinkedHashMap` of 500 keys) + DB `commentarySource != 'PENDING'` check prevent duplicate commentary calls; `useMatchStream.js` `seenSeqsRef` prevents duplicate UI balls.

---

## 22. Security Architecture

- **Password Hashing**: `BCryptPasswordEncoder(10)`.
- **JWT**: HS256 (`jjwt 0.12.6`), `uid`, `name`, `role` claims, 24h default expiration.
- **RBAC**: Public `signup` is hardcoded to `Role.FAN`; `POST /api/matches/{id}/simulate` requires `hasRole('ADMIN')`.
- **Rate Limiting**: `ChatRateLimiter` (5/10s per user) and `GroqRateLimiter` (shared RPM window + `Retry-After` cooldowns).

---

## 23. CORS & Production Configuration

- `SecurityConfig.corsConfigurationSource()` and `WebSocketConfig.registerWebSocketHandlers()` both read `CORS_ALLOWED_ORIGINS`, strip trailing slashes, and allow only configured origins (plus `ExposedHeaders("Retry-After")`).
- Production environment uses `application.yml` with `ddl-auto: validate`, `open-in-view: false`, and HikariCP `maximum-pool-size: 5`.

---

## 24. Deployment Architecture

- **Vercel (Frontend)**: Serves the Vite-built React SPA (`frontend/vercel.json` rewrites all routes to `/index.html` with immutable `/assets/*` caching).
- **Render (Backend)**: `backend/Dockerfile` builds with `maven:3.9-eclipse-temurin-22`, extracts flat JARs (`-Djarmode=tools`), and runs on `eclipse-temurin:22-jre-alpine` under non-root `appuser` with `-XX:+UseSerialGC -Xmx160m`.
- **Neon (Database)**: Managed serverless PostgreSQL connected via SSL JDBC.

---

## 25. Performance & Reliability Decisions

- **Memory Cap**: Explicit `-Xmx160m`, `-XX:MaxMetaspaceSize=112m`, lazy `HttpClient` initialization in `GroqAiService`, and bounded replay (`MAX_REPLAY_BALLS = 200`) keep RSS well within Render's 512 MiB limit.
- **Slow Consumer Protection**: `MatchWebSocketBroadcaster` disconnects clients whose outbound ball queue reaches 200 or generic queue reaches 100.

---

## 26. Known Limitations & Future Scaling Trade-Offs

- **Current Limitation (Single-Instance State)**: `MatchWebSocketBroadcaster` rooms and `ChatRateLimiter` windows live in local JVM memory.
- **Future Scaling Path (Not Yet Implemented)**: To scale horizontally across multiple backend replicas, WebSocket fan-out would move to an external pub/sub broker (e.g., Redis Pub/Sub) and `ChatRateLimiter` to a shared Redis counter, while keeping PostgreSQL `deliveries` as the authoritative replay store.
