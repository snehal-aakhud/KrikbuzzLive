# KRIKBUZZ LIVE — 20-Minute AI Code Walkthrough Preparation

A structured, code-grounded guide for presenting **KRIKBUZZ LIVE** during the 20-minute AccioJob India AI Open Round 2 evaluation.

---

## 1. Key Source Files to Know Inside-Out

| File | Why Evaluators Ask About It |
|---|---|
| `backend/src/main/java/com/krikbuzzlive/service/MatchSimulationScheduler.java` | 3-second `@Scheduled` loop + `AtomicBoolean` overlap guard |
| `backend/src/main/java/com/krikbuzzlive/service/MatchSimulationService.java` | `PESSIMISTIC_WRITE` lock, cricket rules, `afterCommit` broadcast/AI trigger, cycle rollover |
| `backend/src/main/java/com/krikbuzzlive/service/MatchWebSocketBroadcaster.java` | Race-safe `registerAndReplay`, `liveBuffer`, per-client FIFO drain, `fillGapIfNeeded` |
| `backend/src/main/java/com/krikbuzzlive/service/MatchStatsService.java` | SQL `GROUP BY` single source of truth for scorecard & Ask the Match |
| `backend/src/main/java/com/krikbuzzlive/service/PredictionService.java` | Row-locked over locking, `over_scoring_log` once-only scoring, leaderboard |
| `backend/src/main/java/com/krikbuzzlive/service/ChatService.java` & `ChatRateLimiter.java` | 5/10s sliding window, two-tier moderation, `afterCommit` broadcast |
| `backend/src/main/java/com/krikbuzzlive/service/GroqAiService.java` & `GroqRateLimiter.java` | Priority-aware RPM limiter (`HIGH` vs `LOW`), `429` `Retry-After` cooldown, fallbacks |
| `backend/src/main/java/com/krikbuzzlive/service/MatchQueryAiService.java` | SQL `VerifiedAnswer`, out-of-scope refusal, `passesFactCheck` anti-hallucination guard |
| `backend/src/main/java/com/krikbuzzlive/security/SecurityConfig.java` & `JwtService.java` | Stateless HS256 JWT, RBAC (`FAN` vs `ADMIN`), CORS |
| `backend/src/main/resources/db/migration/V1__init.sql` | 7 PostgreSQL tables, unique constraints, indexes |
| `frontend/src/hooks/useMatchStream.js` | REST hydration + WebSocket `?since=<seq>` reconnect & deduplication |
| `backend/Dockerfile` | Multi-stage JDK 22 build, Alpine JRE 22, `-Xmx160m` for 512 MiB Render |

---

## 2. 20-Minute Walkthrough Script

### 0–2 Minutes: Problem & Solution
- **Hook**: Cricket fans on mobile networks drop connections constantly. Polling wastes bandwidth and misses deliveries; naive WebSockets lose balls during reconnects; and raw LLMs hallucinate cricket stats.
- **Solution**: KRIKBUZZ LIVE is a mobile-first live cricket match centre (`demo` match live on Vercel + Render + Neon PostgreSQL) with:
  1. **Commit-before-broadcast** PostgreSQL + WebSocket streaming.
  2. **Sequence-based replay (`?since=<seq>`)** for zero-gap network recovery.
  3. **Over-locked predictions**, **moderated fan chat**, and **SQL-grounded Groq AI**.

### 2–5 Minutes: Architecture & Technology Stack
- Show the live app (`https://krikbuzz-live-rouge.vercel.app`) and `/api/health`.
- Explain the 3 tiers:
  - **Frontend**: React 18 + Vite + Tailwind CSS on Vercel.
  - **Backend**: Java 22 + Spring Boot 3.4.2 in a Docker container on Render (`-Xmx160m` Alpine JRE 22).
  - **Database**: Neon PostgreSQL managed by Flyway (`V1__init.sql`, `ddl-auto: validate`).
  - **AI**: Groq API (`openai/gpt-oss-20b`) via `java.net.http.HttpClient` with deterministic SQL/template fallbacks.

### 5–8 Minutes: Backend API & Database
- Walk through `V1__init.sql`: `users`, `matches`, `match_players`, `deliveries`, `predictions`, `over_scoring_log`, `chat_messages`.
- Emphasize why `deliveries` is the **single source of truth**: `MatchStatsService` runs cycle-scoped SQL `GROUP BY` queries so the live scorecard and Ask the Match never disagree.
- Briefly cover REST controllers (`AuthController`, `MatchController`, `PredictionController`, `ChatController`, `AskController`, `HealthController`) and stateless HS256 JWT (`SecurityConfig`, `JwtService`).

### 8–12 Minutes: Match Simulator & WebSocket
- Open `MatchSimulationScheduler`: `@Scheduled(fixedRateString = "3000")` with `AtomicBoolean tickInProgress` to prevent overlapping ticks.
- Open `MatchSimulationService.recordNextBall`:
  - `findByIdForUpdate` (`PESSIMISTIC_WRITE` row lock on `matches`).
  - Cricket rules: legal balls vs wides/no-balls, strike rotation, `RUN_OUT` vs bowler wickets, `INNINGS_BREAK` → innings 2 chase → `COMPLETED` → `cycle + 1` forever with monotonic `seq`.
  - `TransactionSynchronizationManager.afterCommit()` ensures WebSocket broadcast and async AI commentary only fire *after* PostgreSQL commits.

### 12–15 Minutes: Reconnection & Sequence Recovery
- Open `MatchWebSocketBroadcaster.registerAndReplay` and `useMatchStream.js`:
  - Client tracks `lastSeqRef` and reconnects with exponential backoff to `/ws?matchId=demo&since=<lastSeq>`.
  - Server registers the session (`replaying = true`) **before** querying `deliveries WHERE seq > since` (max 200).
  - Concurrent live balls enter `liveBuffer`, are sorted ascending under `client.lock`, deduplicated against `lastSentSeq`, and any gap `(lastSentSeq + 1 .. seq - 1)` is healed from PostgreSQL via `fillGapIfNeeded`.

### 15–17 Minutes: Predictions, Leaderboard & Chat
- **Predictions (`PredictionService`)**: `0-5`, `6-10`, `11+` buckets; `PESSIMISTIC_WRITE` lock checks `deliveries` count so an over locks as soon as ball 1 is bowled; `over_scoring_log` unique constraint ensures once-only scoring (10/3/0 pts); leaderboard broadcasts via WS `type: "leaderboard"`.
- **Fan Chat (`ChatService`, `ChatRateLimiter`)**: 5 messages per 10 seconds per user (`429` + `Retry-After`), `LocalModerationService` + Groq moderation (`422`), persisted and broadcast `afterCommit`.

### 17–19 Minutes: AI Match Centre
- Open `MatchQueryAiService` & `GroqAiService`:
  - `GroqRateLimiter` reserves interactive slots (`HIGH` priority) for Ask & Moderation, while throttling commentary (`LOW` priority, 15s min interval) and respecting `429 Retry-After`.
  - `MatchQueryAiService` computes `VerifiedAnswer` from SQL first, rejects out-of-scope questions (weather, net worth, future winner), and runs `passesFactCheck()` on Groq output so small LLMs cannot hallucinate player names or scores.

### 19–20 Minutes: Challenges, Trade-offs & Future Improvements
- **Render 512 MiB memory cap**: Solved with Alpine JRE 22, flat extracted JARs, `-Xmx160m`, HikariCP max 5, and bounded replay (`MAX_REPLAY_BALLS = 200`).
- **Trade-off**: In-memory WS rooms and chat rate limiter work great on a single instance; horizontal scaling would add Redis Pub/Sub and Redis rate limiting while keeping PostgreSQL `deliveries` as the replay store.

---

## 3. 32 Technical Questions & Code-Grounded Answers

1. **Why did you choose Spring Boot (Java 22) for the backend?**
   Spring Boot provides strong transactional guarantees (`@Transactional`, `PESSIMISTIC_WRITE`), mature Spring Security + JWT support, Flyway migrations, `@Scheduled` background execution, and raw WebSocket handling (`TextWebSocketHandler`) with predictable memory tuning in Java 22.

2. **Why PostgreSQL instead of an in-memory store or NoSQL?**
   Cricket scoring, prediction locking, and once-only over scoring require ACID transactions, row-level locking (`SELECT ... FOR UPDATE`), and relational `GROUP BY` aggregations (`MatchStatsService`). Unique constraints (`uq_deliveries_match_seq`, `uq_predictions_user_over`, `uq_over_scoring_log`) guarantee data integrity at the database layer.

3. **Why WebSockets instead of HTTP polling?**
   Polling every 1–3 seconds wastes bandwidth, adds HTTP overhead, and introduces latency. WebSockets (`/ws`) push each committed ball immediately (`replayed: false`) over a persistent TCP connection while supporting `"ping"`/`"pong"` heartbeats.

4. **How does the `demo` match simulator work?**
   `DataSeeder` seeds match `id = "demo"` on boot if absent. `MatchSimulationScheduler` runs `@Scheduled(fixedRateString = "${app.simulator.interval-ms:3000}")` guarded by `AtomicBoolean tickInProgress`, calling `MatchSimulationService.recordNextBall("demo")`.

5. **How does the simulator loop forever without breaking `seq`?**
   When innings 1 ends, status becomes `INNINGS_BREAK`; the next tick starts innings 2 chasing `runs + 1`. When innings 2 ends (`COMPLETED`), the next tick increments `cycle`, resets player/match stats to innings 1, and keeps `last_seq` strictly increasing.

6. **How is a ball stored in the database?**
   As an immutable row in `deliveries` with `(match_id, seq)` unique constraint, `cycle`, `innings`, `over_number`, `ball_in_over`, batter/bowler IDs & names, `runs_off_bat`, `extra_runs`, `total_runs`, `extra_type`, `is_legal`, `is_wicket`, `wicket_type`, `score_runs`, `score_wickets`, and `commentary`.

7. **How is the score calculated, and how do you handle wides and no-balls?**
   `MatchStatsService` aggregates `deliveries` via SQL `GROUP BY` scoped to `(match_id, cycle)`. Wides add 1 extra run and do not increment `is_legal` or batter `balls_faced`. No-balls add 1 extra + runs off bat, do not increment `is_legal`, but do increment batter `balls_faced`.

8. **How are run-outs handled vs bowler wickets?**
   In `MatchSimulationService` and `MatchStatsService`, `RUN_OUT` increments team `wickets_fallen` but is excluded from bowler `wickets_taken`.

9. **How do you prevent duplicate ball events or race conditions?**
   `MatchSimulationService.recordNextBall` acquires a `PESSIMISTIC_WRITE` lock on the `matches` row, `deliveries` enforces `UNIQUE(match_id, seq)`, `GroqAiService` deduplicates commentary with a bounded `LinkedHashMap` (500 keys) + DB `commentarySource` check, and `useMatchStream.js` tracks `seenSeqsRef`.

10. **Why broadcast WebSocket messages in `afterCommit`?**
    If a broadcast happened before `COMMIT` and the transaction rolled back (or another thread queried the DB immediately), clients would see phantom data or miss the row. `TransactionSynchronizationManager.afterCommit()` ensures PostgreSQL has committed first.

11. **How does a disconnected client catch up without missing a ball?**
    `useMatchStream.js` tracks `lastSeqRef` and reconnects with exponential backoff to `/ws?matchId=demo&since=<lastSeq>`. `MatchWebSocketBroadcaster.registerAndReplay` registers the session (`replaying = true`) *before* querying `deliveries WHERE seq > since`, replays missed balls, drains concurrently buffered live balls in ascending `seq` order, and heals any gap with `fillGapIfNeeded`.

12. **What if a client connects with `since=0` on a match with 17,000+ balls?**
    Both `MatchWebSocketBroadcaster` and `MatchService.getBallsSince` bound replay to `MAX_REPLAY_BALLS = 200` (fetching newest-first `PageRequest.of(0, 200)` and reversing), preventing JVM heap spikes.

13. **How are concurrent WebSocket connections managed?**
    Sessions are wrapped in `ConcurrentWebSocketSessionDecorator(2000ms, 128KB)`, stored in `ConcurrentHashMap<String, CopyOnWriteArraySet<ClientSession>>`, and drained per client via `wsBroadcastExecutor` (2–4 threads) using an `AtomicBoolean draining` flag so slow clients never block fast clients or the simulator.

14. **How do you protect against slow WebSocket consumers exhausting memory?**
    Each `ClientSession` caps `inboundBalls` at 200 and `inboundGeneric` at 100; if full, `closeAndUnregister` disconnects the slow client.

15. **How does authentication work?**
    Stateless HS256 JWT (`jjwt 0.12.6`) with `BCryptPasswordEncoder(10)`. `JwtAuthenticationFilter` validates `Authorization: Bearer <token>` and populates `SecurityContext`. `JwtService` requires a >=32-byte `JWT_SECRET` outside the `test` profile.

16. **How do you prevent privilege escalation on signup?**
    `AuthService.signup` hardcodes `Role.FAN`. `Role.ADMIN` can only be seeded at startup via `ADMIN_EMAIL` / `ADMIN_PASSWORD` environment variables in `DataSeeder`.

17. **How are predictions locked so users can't bet on an over in progress?**
    `PredictionService.placePrediction` acquires `PESSIMISTIC_WRITE` on `matches`, verifies `status == LIVE`, checks `targetOver >= currentOver`, and verifies `deliveryRepository.countByMatchIdAndCycleAndInningsAndOverNumber(...) == 0`.

18. **How are predictions scored, and how do you prevent double-scoring?**
    On the 6th legal ball of an over, `PredictionService.scoreCompletedOver` sums `total_runs` for that over, maps to `0-5`, `6-10`, or `11+`, awards **10** (exact), **3** (adjacent), or **0** points, and writes to `over_scoring_log` which has `UNIQUE(match_id, cycle, innings, over_number)`.

19. **How is the leaderboard calculated?**
    `PredictionService.getLeaderboard` aggregates `scored = true` predictions per user and sorts by `totalPoints DESC`, `exactHits DESC`, `predictionsCount ASC`.

20. **How does fan chat persist and enforce rate limits?**
    `ChatRateLimiter` enforces a sliding window of 5 messages per 10 seconds per user (`HTTP 429` + `Retry-After`). `ChatService` moderates first, persists to `chat_messages`, and broadcasts `type: "chat"` post-commit.

21. **How does chat moderation work?**
    Two tiers: `LocalModerationService` regex check runs first (instant, zero API cost), followed by `GroqAiService.moderateChatMessage` (`HIGH` priority, `temperature = 0.0`, JSON verdict). Blocked messages return `HTTP 422`.

22. **How does Ask the Match receive live match context?**
    `MatchStatsService.compute(match)` runs SQL `GROUP BY` queries on `deliveries` for `(matchId, cycle)` and `MatchQueryAiService.buildVerifiedSnapshot` serializes sorted batting/bowling rankings, `verifiedSqlAnswer`, and the last 8 deliveries into JSON.

23. **How do you prevent the LLM from hallucinating cricket stats?**
    `MatchQueryAiService` computes an authoritative `VerifiedAnswer` from SQL first, passes `verifiedSqlAnswer` to Groq, and runs `passesFactCheck(candidate, verified)` to verify every required player name and number is preserved—falling back to the exact SQL answer if Groq fails fact-checking.

24. **What happens when Groq is unavailable or returns HTTP 429?**
    - **Commentary**: Falls back to `GroqAiService.buildTemplateCommentary(ball)` (`TEMPLATE_FALLBACK`).
    - **Ask the Match**: Returns `verified.answer()` (`grounded: true, aiPowered: false`).
    - **Moderation**: Falls back to `LocalModerationService` (`MODERATION_FAIL_CLOSED=false` by default).
    - `GroqRateLimiter` activates a shared cooldown from `Retry-After` (capped at `maxCooldownMs = 60000`).

25. **How does `GroqRateLimiter` prioritize user-facing AI over background commentary?**
    It reserves `reservedInteractiveSlots` (default 2 of 10 RPM) for `HIGH` priority calls (Ask the Match & moderation) and enforces `commentaryMinIntervalMs` (15s) on `LOW` priority commentary.

26. **How is CORS configured for REST and WebSockets?**
    Both `SecurityConfig.corsConfigurationSource()` and `WebSocketConfig.registerWebSocketHandlers()` parse `CORS_ALLOWED_ORIGINS`, strip trailing slashes, and enforce the allow-list.

27. **How is the project deployed and tuned for Render's 512 MiB container?**
    Frontend is on Vercel (`frontend/vercel.json` SPA rewrites). Backend uses `backend/Dockerfile` with multi-stage JDK 22 build, flat extracted JARs (`-Djarmode=tools`), Alpine JRE 22, `-XX:+UseSerialGC`, `-Xmx160m`, Tomcat max 25 threads, and HikariCP max 5 connections.

28. **Why `ddl-auto: validate` with Flyway?**
    Flyway (`V1__init.sql`) owns schema evolution deterministically; Hibernate `validate` ensures entity mappings match PostgreSQL on startup and fails fast on drift.

29. **How is the frontend tested/built, and what backend tests exist?**
    Frontend builds with `npm run build` (Vite). Backend has 9 JUnit 5 suites (39 tests total) covering SQL grounding & hallucination guards, Groq rate limiting/retries, JWT security, prediction scoring, scheduler concurrency, memory bounds, and 50-client WebSocket concurrency.

30. **What are the current scalability limitations?**
    `MatchWebSocketBroadcaster` rooms and `ChatRateLimiter` windows are stored in single-JVM memory, and Render Free Tier has cold starts after inactivity. Scaling to multiple backend instances would require Redis Pub/Sub for WebSocket fan-out and Redis for rate limiting.
