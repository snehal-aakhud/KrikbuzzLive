# KRIKBUZZ LIVE — Architecture Documentation

## System Overview

KRIKBUZZ LIVE is a real-time live cricket match centre powered by Spring Boot 3, PostgreSQL, raw Spring WebSockets, Groq AI, and React + Vite + Tailwind CSS.

```text
+-----------------------------------------------------------------------+
|                       React + Vite Frontend                           |
|  - Scoreboard, Ball-by-Ball Commentary, Predictions, Leaderboard      |
|  - Fan Chat, Ask the Match AI, Auth (Signup/Login), Admin Controls    |
|  - Axios REST client + Reconnecting WebSocket client (since=<seq>)    |
+--------------------+-------------------------------+------------------+
                     | HTTP/REST (JSON + JWT)        | WS /ws?matchId=demo&since=<seq>
                     v                               v
+-----------------------------------------------------------------------+
|                    Spring Boot 3 Backend (Java 22)                    |
|                                                                       |
|  Security Layer: JWT Filter + BCrypt + RBAC (FAN / ADMIN)             |
|  REST Controllers: Auth, Match, Balls, Prediction, Chat, Ask, Health  |
|  Core Services:                                                       |
|    - MatchSimulationService (@Scheduled every 3s, @Transactional)     |
|    - MatchWebSocketBroadcaster (replay + live buffer, dedup by seq)   |
|    - PredictionService (over lock, idempotent once-only scoring)      |
|    - ChatService (sliding-window rate limit + AI moderation)          |
|    - GroqAiService (async commentary, grounded Ask, chat moderation)  |
+--------------------+-------------------------------+------------------+
                     | JDBC / JPA / Flyway           | HTTPS (Backend only)
                     v                               v
+-----------------------------------+   +-------------------------------+
|          PostgreSQL 17            |   |           Groq API            |
|  users, matches, players,         |   |  - Ball commentary (async)    |
|  deliveries, predictions,         |   |  - Grounded match Q&A         |
|  over_scoring_log, chat_messages  |   |  - Chat content moderation    |
+-----------------------------------+   +-------------------------------+
```

## Key Architectural Guarantees

### 1. Monotonic Delivery Sequencing & Persistence-First Broadcast
- Every delivery is executed inside a `@Transactional` boundary acquiring a pessimistic write lock (`PESSIMISTIC_WRITE`) on the `matches` row.
- `seq` is strictly increasing per match (`1, 2, 3, ...`) and enforced with `UNIQUE (match_id, seq)`.
- WebSocket broadcast and async AI commentary are scheduled via `TransactionSynchronizationManager.registerSynchronization(... afterCommit)`.
- A ball is **never** broadcast before PostgreSQL commits it.

### 2. Gap-Free, Duplicate-Free WebSocket Replay
Endpoint: `ws://<host>/ws?matchId=demo&since=<seq>`

Each WebSocket session tracks `{ replaying, lastSentSeq, liveBuffer }` protected by a per-session lock:
1. Session is registered in the match broadcast room with `replaying = true` before querying PostgreSQL.
2. All balls with `seq > since` are queried in ascending order and sent to the session, updating `lastSentSeq`.
3. Under the session lock, any live balls buffered during step 2 are drained in ascending order, skipping any `seq <= lastSentSeq`.
4. `replaying` becomes `false`; subsequent live events only emit if `seq > lastSentSeq`.
5. Each session is wrapped with `ConcurrentWebSocketSessionDecorator` so slow consumers cannot stall delivery to other clients (50+ concurrent clients < 1s target).

### 3. Prediction Locking & Once-Only Scoring
- Buckets: `0-5`, `6-10`, `11+`.
- Predictions target the **next over** (`overNumber > currentStartedOver`). Once the first ball of an over is bowled, predictions lock (`409 Conflict`).
- Duplicate prevention is enforced at the DB level via `UNIQUE (match_id, user_id, cycle, innings, over_number)`.
- When the 6th legal ball of an over completes, `over_scoring_log` (`UNIQUE (match_id, cycle, innings, over_number)`) guarantees scoring runs strictly once:
  - Exact bucket: `10` points
  - Adjacent bucket: `3` points
  - Non-adjacent bucket: `0` points

### 4. Fan Chat Safety & Rate Limiting
- Thread-safe sliding window enforces max `5` messages per user per `10` seconds (`HTTP 429`).
- Moderation runs before persistence: local deterministic abuse guard + Groq LLM classifier (when `GROQ_API_KEY` is configured).
- Abusive content returns `HTTP 422 Unprocessable Entity` and is neither saved nor broadcast.
- Groq outages/timeouts are caught safely without crashing the endpoint; local moderation still filters abusive content.

### 5. Grounded AI & Async Commentary
- **Commentary**: Executed asynchronously on a bounded `aiTaskExecutor` pool after DB commit; never delays WebSocket ball delivery. Persists commentary and pushes a `{ type: "commentary" }` update.
- **Ask the Match**: Queries live match records, batter/bowler scorecards, recent deliveries, extras, partnerships, and leaderboard from PostgreSQL first. The LLM only formats answers from that JSON snapshot and must refuse questions not answerable from the database.
- When `GROQ_API_KEY` is absent, deterministic grounded fallbacks ensure every workflow remains testable while clearly exposing `aiPowered: false` / `commentarySource: "TEMPLATE_FALLBACK"`.

## Always-Live Demo Continuity
- Match `demo` auto-seeds on application startup and is ticked every 3 seconds by `MatchSimulationScheduler` even when zero clients are connected.
- Innings 1 -> Innings 2 -> fresh cycle rollover (`cycle` increments) ensures continuous live action without ever resetting `seq` or violating prediction uniqueness constraints.
