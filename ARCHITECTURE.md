# KRIKBUZZ LIVE — Architecture Documentation

> Production architecture, database schema, real-time delivery guarantees, prediction scoring, AI grounding pipeline, trade-offs, and 100,000-fan scaling plan.

## 1. System Architecture Diagram

```text
                        +---------------------------------------+
                        |     Fans / Admins (Web & Mobile)      |
                        |   React 18 + Vite + Tailwind + Axios  |
                        |     Reconnecting WS (?since=<seq>)    |
                        +-------------------+-------------------+
                                            |
                       HTTPS / REST + JWT   |   WSS /ws?matchId=demo&since=<seq>
                                            v
+-------------------------------------------------------------------------------+
|                     Spring Boot 3.4.2 Backend (Java 22)                       |
|                                                                               |
|  [Security Filter Chain]                                                      |
|    - Stateless JWT auth (HS256, jjwt 0.12.6) + BCrypt(10)                     |
|    - RBAC: FAN (public signup) / ADMIN (env-seeded only)                      |
|    - Strict CORS + WebSocket origin allow-list                                |
|                                                                               |
|  [REST Controllers]                                                           |
|    - HealthController         GET  /api/health                                |
|    - AuthController           POST /api/auth/signup, /login                   |
|    - MatchController          GET  /api/matches, /{id}, /{id}/balls?since=N   |
|                               POST /api/matches/{id}/simulate (ADMIN only)    |
|    - PredictionController     POST /api/matches/{id}/predictions              |
|                               GET  /api/matches/{id}/predictions/me           |
|                               GET  /api/matches/{id}/leaderboard              |
|    - ChatController           GET/POST /api/matches/{id}/chat                 |
|    - AskController            POST /api/matches/{id}/ask                      |
|                                                                               |
|  [Core Services]                                                              |
|    - MatchSimulationScheduler   @Scheduled(3s) continuous tick (even 0 users) |
|    - MatchSimulationService     PESSIMISTIC_WRITE lock, monotonic seq         |
|    - MatchStatsService          SQL GROUP BY single source of truth           |
|    - MatchWebSocketBroadcaster  Register->Replay->Buffer->FIFO Drain + GapHeal|
|    - PredictionService          Row-locked over lock, once-only scoring       |
|    - ChatService                5/10s sliding window + afterCommit broadcast  |
|    - GroqAiService              Async commentary, moderation, grounded Q&A    |
|    - MatchQueryAiService        Verified SQL answer + LLM fact-check guard    |
+-------------------------+---------------------------------+-------------------+
                          | JDBC / HikariCP / Flyway        | HTTPS (Backend only)
                          v                                 v
        +----------------------------------+    +-------------------------------+
        |          PostgreSQL 17           |    |           Groq API            |
        |  users, matches, match_players,  |    |  Model: llama-3.1-8b-instant  |
        |  deliveries, predictions,        |    |  - Async ball commentary      |
        |  over_scoring_log, chat_messages |    |  - Grounded match Q&A         |
        +----------------------------------+    |  - Chat content moderation    |
                                                +-------------------------------+
```

## 2. Database Schema & Constraints

Managed by Flyway (`backend/src/main/resources/db/migration/V1__init.sql`). Hibernate runs with `ddl-auto: validate` in production so schema drift fails fast.

| Table | Purpose | Key Constraints & Indexes |
|---|---|---|
| `users` | Registered fans and env-seeded admins | `PK(id)`, `UNIQUE(email)`, BCrypt `password_hash`, `role IN (FAN, ADMIN)` |
| `matches` | Live match header & state machine (`LIVE`, `INNINGS_BREAK`, `COMPLETED`) | `PK(id)`, tracks `cycle`, `innings`, `last_seq`, `legal_balls`, `runs`, `wickets`, `extras`, `wides`, `no_balls`, `target_runs`, active striker/non-striker/bowler IDs |
| `match_players` | Team rosters per match & cached display fields | `PK(id)`, `FK(match_id) ON DELETE CASCADE`, `INDEX(match_id, team_short, batting_order)` |
| `deliveries` | Immutable append-only ball-by-ball event log (**authoritative source of truth**) | `PK(id)`, `UNIQUE(match_id, seq)`, `INDEX(match_id, seq)`, `INDEX(match_id, cycle, innings, over_number)` |
| `predictions` | Fan run-bucket predictions (`0-5`, `6-10`, `11+`) | `PK(id)`, `UNIQUE(match_id, user_id, cycle, innings, over_number)`, `INDEX(match_id, cycle, innings, over_number, scored)`, `INDEX(match_id, user_id, scored)` |
| `over_scoring_log` | Idempotency ledger ensuring each over is scored strictly once | `PK(id)`, `UNIQUE(match_id, cycle, innings, over_number)` |
| `chat_messages` | Persisted, moderated fan chat messages | `PK(id)`, `INDEX(match_id, created_at DESC)` |

### Why `deliveries` Is the Single Source of Truth
Live scoreboard summaries (`GET /api/matches/{id}`), batting/bowling scorecards, and **Ask the Match** (`POST /api/matches/{id}/ask`) all compute statistics through `MatchStatsService` using cycle-scoped SQL `GROUP BY` aggregations directly on `deliveries`:
- **Runs off bat vs. extras**: `SUM(runs_off_bat)` for batters; `SUM(total_runs)` for innings & bowler conceded runs.
- **Legal deliveries & balls faced**: Wides and no-balls do **not** increment `is_legal` / overs / bowler balls bowled. Wides do **not** increment batter balls faced; no-balls **do** increment batter balls faced (standard cricket laws).
- **Wickets**: `RUN_OUT` counts toward team `wickets_fallen` but is excluded from bowler `wickets_taken`.
- **Cycle scoping**: Demo rollover increments `cycle` while keeping `seq` strictly monotonic forever; SQL aggregations filter by `(match_id, cycle)` so prior demo cycles never pollute the current match.

## 3. WebSocket Replay & Race-Safe Live Handoff

Endpoint: `ws://<host>/ws?matchId=demo&since=<seq>`

### Commit-Before-Broadcast
`MatchSimulationService.recordNextBall` acquires a `PESSIMISTIC_WRITE` lock on the `matches` row, increments `last_seq`, inserts the `deliveries` row, updates match/player state, and scores a completed over if applicable. WebSocket broadcast and async AI commentary are registered via `TransactionSynchronizationManager.registerSynchronization(... afterCommit)`. A delivery is **never** broadcast before PostgreSQL commits it.

### Replay → Live Handoff Protocol (`MatchWebSocketBroadcaster`)
1. **Subscribe first**: The session is decorated with `ConcurrentWebSocketSessionDecorator(2000ms, 128KB)` and inserted into `rooms[matchId]` with `replaying = true` **before** querying PostgreSQL.
2. **Replay**: Query `deliveries WHERE match_id = ? AND seq > since ORDER BY seq ASC` and send each row as `{"type":"ball","seq":N,"replayed":true,...}`, advancing `client.lastSentSeq`.
3. **Buffer & drain**: Any live ball broadcast while step 2 ran is placed in `client.inboundBalls` and moved into `client.liveBuffer` under `client.lock`. Under the same lock, `liveBuffer` is sorted ascending, any `seq <= lastSentSeq` is skipped (deduplication), any unexpected gap `(lastSentSeq+1 .. seq-1)` is healed from PostgreSQL, and remaining balls are sent.
4. **Live FIFO streaming**: `replaying` flips to `false`. Each client drains `inboundBalls` strictly through a single active `drainClient` task (`AtomicBoolean draining`), sorting batches ascending, skipping duplicates, and healing any out-of-order commit gap from PostgreSQL before updating `lastSentSeq`.

```text
Client connects (?since=10)
  -> Register in room (replaying=true)
  -> Query DB seq > 10  [concurrent live ball #13 arrives -> buffered]
  -> Send #11, #12 (replayed=true, lastSentSeq=12)
  -> Drain buffer sorted: #13 > 12 -> send #13 (lastSentSeq=13)
  -> replaying = false
  -> Live deliveries drain via per-client FIFO + gap-heal
```

This guarantees **zero gaps, zero duplicates, and strict ascending `seq` order** per client across reconnections and rapid delivery bursts.

## 4. Prediction Locking & Once-Only Scoring

- **Buckets**: `0-5`, `6-10`, `11+`.
- **Submission & Lock (`PredictionService.placePrediction`)**:
  - Acquires `PESSIMISTIC_WRITE` on the `matches` row so lock checks cannot race with the first ball of an over committing.
  - Rejects submissions when match status is not `LIVE` (`409 INNINGS_NOT_OPEN`).
  - Rejects any over that has already started (`targetOver < currentOver` or `COUNT(deliveries in over) > 0` → `409 OVER_LOCKED`).
  - Prevents duplicates at both service and database layer via `UNIQUE (match_id, user_id, cycle, innings, over_number)` (`409 DUPLICATE_PREDICTION`).
- **Once-Only Scoring (`PredictionService.scoreCompletedOver`)**:
  - Triggered strictly when the 6th legal delivery completes an over.
  - Checks and inserts into `over_scoring_log` with `UNIQUE (match_id, cycle, innings, over_number)` inside the transaction.
  - Scoring matrix:
    - Exact bucket match: **10 points**
    - Adjacent bucket (`|idx_pred - idx_actual| == 1`): **3 points**
    - Non-adjacent (`0-5` vs `11+`): **0 points**
  - Leaderboard aggregates all scored predictions, sorted by `totalPoints DESC, exactHits DESC, predictionsCount ASC`, and broadcasts `type: "leaderboard"` post-commit.

## 5. AI Grounding & Async Pipeline

All Groq calls run server-side only (`GROQ_API_KEY` is never exposed to the browser).

1. **Async Ball Commentary (`GroqAiService.generateAndPersistCommentaryAsync`)**:
   - Executes on bounded `@Async("aiTaskExecutor")` pool (2 core, 6 max, 200 queue) **after** DB commit and live WebSocket ball broadcast.
   - Prompts Groq with exact stored ball facts only (over, batter, bowler, event, runs, extras, wicket, updated score).
   - Persists `commentary` and `commentary_source` (`GROQ` or `TEMPLATE_FALLBACK`) and pushes a separate `{"type":"commentary","seq":N,...}` event.
2. **Ask the Match Grounding (`MatchQueryAiService`)**:
   - Queries `MatchStatsService` (SQL `GROUP BY` on `deliveries`) first for both full match and current innings.
   - Detects scope (`FULL_MATCH`, `CURRENT_INNINGS`, `INNINGS_1`, `INNINGS_2`) and team/player filters using word-boundary regexes (avoiding substring traps).
   - Refuses out-of-scope questions (weather, toss, umpire, salary, future predictions, unknown players) with `"I cannot answer that from the available match records."`.
   - When Groq is enabled, sends pre-computed sorted rankings and `verifiedSqlAnswer`. A deterministic `passesFactCheck(...)` guard verifies the LLM output preserves the exact SQL player name and numeric anchors; if the model hallucinates or contradicts SQL, the backend rejects the LLM wording and returns the verified SQL answer.
3. **Chat Moderation (`ChatService` + `GroqAiService` + `LocalModerationService`)**:
   - Enforces sliding-window rate limit (**5 messages / user / 10 seconds** → `HTTP 429` with `Retry-After`).
   - Runs fast local pattern guard first, then Groq JSON moderation classifier (`{"allowed": bool, "reason": "..."}`) before DB insert.
   - Abusive messages return `HTTP 422` and are neither persisted nor broadcast.
   - Groq outages/timeouts fall back safely to `LOCAL_FALLBACK` (or `503` when `MODERATION_FAIL_CLOSED=true`).
   - Approved messages persist first and broadcast over WebSocket strictly in `afterCommit`.

## 6. Technical Trade-Offs

| Decision | Benefit | Trade-Off |
|---|---|---|
| Raw Spring WebSocket (`/ws`) over STOMP/SockJS | Matches exact `/ws?matchId=demo&since=<seq>` contract; lower framing overhead and simpler replay | Must implement room routing, heartbeat, and replay/dedup explicitly |
| Pessimistic row lock on `matches` | Strictly gap-free monotonic `seq` and race-free prediction locking | Single-writer per match (ideal for 1 ball / 3s; shardable per match) |
| SQL `GROUP BY` on `deliveries` instead of trusting cached columns | Zero drift between live scorecard and Ask the Match | Slightly heavier read query per request (easily cached/materialized at higher scale) |
| In-memory WS room registry & rate limiter | Simple, zero extra infra for hackathon deployment | Single-node state; requires Redis Pub/Sub & Redis Lua rate limits for multi-instance scale |
| Graceful grounded fallbacks when `GROQ_API_KEY` is absent | Deterministic testability and outage resilience | Live LLM phrasing requires configuring `GROQ_API_KEY` |

## 7. Scaling Plan for 100,000 Concurrent Fans

1. **Decouple Write Path from Fan-Out**:
   - Keep a single match-writer leader (or Kafka/Redpanda partitioned by `matchId`) committing deliveries to PostgreSQL.
   - Publish committed ball/chat/leaderboard events to **Redis Streams / Pub-Sub** (or Kafka topic `match-events`).
2. **Stateless Real-Time Edge Tier**:
   - Run 20–40 horizontally scaled WebSocket gateway nodes (each holding 2,500–5,000 Netty/Go/Node/Spring WebFlux WS connections behind an L4/L7 ALB with sticky-less upgrade).
   - Each node maintains an in-memory ring buffer of the last ~500 deliveries per match to serve fast `?since=<seq>` reconnects without hitting PostgreSQL; cold replays older than the buffer hit a PostgreSQL read replica or Redis Stream.
3. **Database Scaling**:
   - Primary PostgreSQL for writes (`deliveries`, `predictions`, `chat_messages`); 2–3 read replicas for scorecards, leaderboards, and historical replay.
   - Partition `deliveries`, `predictions`, and `chat_messages` by `match_id` / time.
   - Replace per-request `GROUP BY` aggregation with incrementally updated **Redis hashes** or a **materialized summary table** updated synchronously in the writer transaction (preserving the single-source-of-truth invariant).
   - Use **PgBouncer** transaction pooling in front of PostgreSQL.
4. **Caching & CDN**:
   - Serve the Vite static bundle via CDN (Cloudflare/CloudFront).
   - Cache `GET /api/matches`, `GET /api/matches/{id}/leaderboard`, and `GET /api/matches/{id}` with 1–2s micro-caching + ETag/Redis.
5. **Distributed Rate Limiting & AI Backpressure**:
   - Move `ChatRateLimiter` to a Redis sliding-window Lua script so 5 msg/10s holds globally across gateway nodes.
   - Offload Groq AI commentary & moderation to a dedicated worker queue (SQS/Kafka) with circuit breakers, token budgets, and cached commentary deduplication.
   - Load-shed non-essential fan chat fan-out (batch chat frames every 200–500ms) during wicket/boundary spikes so `type=ball` always meets the sub-second SLA.
6. **Observability & SRE**:
   - Export Prometheus/OpenTelemetry metrics: `ws_connected_clients`, `ball_commit_to_fanout_ms` (p50/p95/p99), `ws_replay_gap_heals_total`, `prediction_lock_conflicts_total`, `groq_latency_ms`, `groq_error_rate`.
   - Zero-downtime rolling deploys with `SIGTERM` WS drain (clients auto-reconnect with `?since=<lastSeq>`).
