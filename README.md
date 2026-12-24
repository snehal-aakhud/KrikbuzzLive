# KRIKBUZZ LIVE — Real-Time Cricket Match Centre with AI

**A full-stack, mobile-first live cricket match centre featuring sub-second WebSocket ball streaming, gap-free reconnection replay, next-over fan predictions, moderated live chat, and database-grounded Groq AI commentary & Q&A.**

Built for **AccioJob India AI Open — Round 2 (Full Stack Developer Category)**.

---

## Live Deployment Links

| Service | Platform | Live URL |
|---|---|---|
| **Frontend (React + Vite)** | Vercel | https://krikbuzz-live-rouge.vercel.app |
| **Backend (Spring Boot 3.4.2)** | Render | https://krikbuzzlive-uc2s.onrender.com |
| **Health Check** | Render | https://krikbuzzlive-uc2s.onrender.com/api/health |
| **Live Match API (`demo`)** | Render | https://krikbuzzlive-uc2s.onrender.com/api/matches/demo |
| **Source Repository** | GitHub | https://github.com/snehal-aakhud/KrikbuzzLive |

---

## 1. Project Overview

**KRIKBUZZ LIVE** is a real-time cricket broadcast and fan-engagement platform. It simulates a continuous, always-live T20 cricket match (`id = "demo"`) with realistic cricket rules (legal deliveries, strike rotation, wides, no-balls, run-outs, innings breaks, chases, and automatic cycle rollover), persists every delivery to PostgreSQL, and pushes updates to all connected fans over WebSockets within milliseconds of database commit.

Beyond live scoring, fans can:
- **Predict** the run bucket (`0–5`, `6–10`, or `11+`) of upcoming overs before they start, earning points on a live **Leaderboard**.
- **Chat** in real time with rate-limiting (5 messages / 10 seconds) and two-tier AI + local content moderation.
- **Ask the Match AI** natural-language questions about the live game, answered strictly from PostgreSQL `deliveries` aggregations with a hallucination-prevention fact-check guard.

---

## 2. Problem Statement & Solution

### Problem Statement
Build a mobile-first live cricket match centre with AI that delivers:
- Sub-second live scoreboard and ball-by-ball commentary updates via WebSockets.
- Seamless network recovery so a fan who drops offline catches up without missing a single delivery.
- Interactive fan predictions with over-start locking, once-only scoring, and a live leaderboard.
- Persistent, moderated fan chat.
- An always-live `"demo"` match simulator ticking at least once every 3 seconds in an infinite loop.
- LLM integration for commentary, Q&A, and chat moderation backed by persistent storage.

### Solution Architecture
- **Single Source of Truth (`deliveries`)**: Every ball is committed to PostgreSQL under a `PESSIMISTIC_WRITE` match lock with a strictly monotonic `seq` number before any WebSocket frame is broadcast (`TransactionSynchronization.afterCommit()`).
- **Zero-Gap Network Recovery**: Clients track `lastSeq` and reconnect to `/ws?matchId=demo&since=<lastSeq>`. The server registers the client in `replaying = true` mode *before* querying PostgreSQL, replays missed balls, drains concurrently buffered live balls in ascending `seq` order, and heals any unexpected `seq` gaps directly from PostgreSQL.
- **Anti-Hallucination AI Pipeline**: `MatchStatsService` computes authoritative SQL `GROUP BY` aggregations from `deliveries`. `MatchQueryAiService` passes those pre-computed rankings to Groq (`openai/gpt-oss-20b`) and verifies that required player names and numbers appear in the LLM output—falling back to the exact SQL answer if the LLM fails, hits rate limits, or hallucinates.

---

## 3. Key Highlights

- **Commit-Before-Broadcast**: WebSocket events (`ball`, `commentary`, `chat`, `leaderboard`) are emitted strictly after PostgreSQL transaction commit.
- **50-Client Concurrency Verified**: Tested with 50 simultaneous WebSocket clients receiving concurrent deliveries in ~106 ms with 0 gaps, 0 duplicates, and 0 out-of-order frames.
- **Production-Hardened for 512 MiB Containers**: Multi-stage Alpine JRE 22 Docker build with flat extracted JARs, `-XX:+UseSerialGC`, `-Xmx160m`, HikariCP pool capped at 5 connections, and bounded replay/history pages (`MAX_REPLAY_BALLS = 200`).
- **Priority-Aware Groq Rate Limiter**: Shared sliding-window RPM limiter (`GroqRateLimiter`) reserves interactive slots (`HIGH` priority) for **Ask the Match** and **Chat Moderation**, while throttling background commentary (`LOW` priority) and honoring `Retry-After` cooldowns.

---

## 4. Requirement-to-Implementation Audit

Every official AccioJob requirement mapped directly to verified repository components:

| Req | Feature | Implementation | Backend Component | Frontend Component | Verification Status |
|---|---|---|---|---|---|
| **A** | Mobile-first live cricket match centre | Responsive dark sports UI (`lg:grid-cols-12`, Tailwind CSS) | `MatchController` | `DashboardPage.jsx`, `MatchesPage.jsx` | **Implemented and verified** (`npm run build`, live Vercel URL HTTP 200) |
| **B** | Sub-second live scoreboard updates | Post-commit WS push (`type: "ball"`) + detail refresh | `MatchWebSocketBroadcaster`, `MatchSimulationService` | `LiveScoreboard.jsx`, `useMatchStream.js` | **Implemented and verified** (`WebSocketConcurrencyTest`, live WSS stream) |
| **C** | Ball-by-ball feed | Monotonic `seq` deliveries + async AI/template commentary | `DeliveryRepository`, `GroqAiService` | `CommentaryFeed.jsx` | **Implemented and verified** (`GET /api/matches/demo/balls`, live UI) |
| **D** | Network recovery (no missed balls) | `since=<seq>` replay + live buffer + gap healing + exponential backoff | `MatchWebSocketBroadcaster`, `MatchController` | `useMatchStream.js` | **Implemented and verified** (`WebSocketConcurrencyTest`, live WSS `?since=` test) |
| **E** | Next-over predictions | `0-5`, `6-10`, `11+` buckets, row-locked over lock, once-only scoring (10/3/0) | `PredictionController`, `PredictionService` | `PredictionPanel.jsx` | **Implemented and verified** (`PredictionScoringUnitTest`, `KrikbuzzIntegrationTest`) |
| **F** | Live leaderboard | Aggregated `predictions` sorted by points/exact hits + WS broadcast | `PredictionService.getLeaderboard`, `MatchWebSocketBroadcaster` | `LeaderboardPanel.jsx` | **Implemented and verified** (live `GET /api/matches/demo/leaderboard` HTTP 200) |
| **G** | Fan chat | Persisted chat, 5 msgs/10s sliding window, moderation, WS broadcast | `ChatController`, `ChatService`, `ChatRateLimiter` | `FanChatPanel.jsx` | **Implemented and verified** (`KrikbuzzIntegrationTest`, live `GET /api/matches/demo/chat`) |
| **H** | Ask the Match AI | SQL `GROUP BY` stats + Groq Q&A + fact-check guard + strict refusal | `AskController`, `MatchQueryAiService`, `MatchStatsService` | `AskMatchPanel.jsx` | **Implemented and verified** (`AskTheMatchAuditIntegrationTest`, live `POST /ask` HTTP 200) |
| **I** | Full REST API | Auth, Matches, Balls, Simulate, Predictions, Leaderboard, Chat, Ask, Health | `controller/*` (6 controllers) | `lib/api.js` | **Implemented and verified** (39 backend tests + live endpoint probes) |
| **J** | WebSocket hub | `/ws?matchId=<id>&since=<seq>` with per-client FIFO drain | `WebSocketConfig`, `MatchWebSocketHandler` | `useMatchStream.js` | **Implemented and verified** (`WebSocketConcurrencyTest`, live WSS connection) |
| **K** | Continuous `demo` ball simulator | `@Scheduled` 3000 ms fixed-rate loop, `INNINGS_BREAK` & `cycle` rollover | `MatchSimulationScheduler`, `MatchSimulationService`, `DataSeeder` | `Navbar.jsx` (Admin trigger) | **Implemented and verified** (live `demo` at Cycle 71, `seq` 17660+, ~3s cadence) |
| **L** | Persistent PostgreSQL storage | Flyway `V1__init.sql`, 7 tables, `ddl-auto: validate` | `entity/*`, `repository/*`, `V1__init.sql` | — | **Implemented and verified** (Neon PostgreSQL live, `/api/health` `database: "UP"`) |
| **M** | LLM integration (commentary, Q&A, moderation) | Groq `openai/gpt-oss-20b` with rate limiter & deterministic fallbacks | `GroqAiService`, `GroqRateLimiter`, `LocalModerationService` | `CommentaryFeed.jsx`, `AskMatchPanel.jsx`, `FanChatPanel.jsx` | **Implemented and verified** (`GroqAiServiceTest`, `GroqRateLimiterAndRetryTest`, `/api/health` `aiConfigured: true`) |

---

## 5. Feature Deep Dive

### 5.1 Live Match Centre
- Displays team badges, current score (`runs/wickets`), overs (`legalBalls` formatted as `O.B`), current run rate, required run rate & target in 2nd innings, active striker/non-striker stats, current bowler figures, partnership, and the current over's ball pills (`0`–`6`, `W`, `WD`, `NB`).
- Supports browsing all matches via `/matches` (`MatchesPage.jsx`) and deep-linking to `/matches/:id` (`DashboardPage.jsx`, defaulting to `demo`).

### 5.2 Ball-by-Ball Scoring & Commentary
- Each delivery is assigned a strictly monotonic `seq` per match and persisted to `deliveries`.
- Cricket-accurate rules:
  - **Wides (`WD`)**: Add 1 extra run; do *not* increment legal balls, overs, bowler balls bowled, or batter balls faced.
  - **No-balls (`NB`)**: Add 1 extra run + any runs off the bat; do *not* increment legal balls or overs, *do* credit batter balls faced and runs off bat.
  - **Wickets (`W`)**: `CAUGHT`, `BOWLED`, `LBW`, `RUN_OUT`. `RUN_OUT` increments team wickets fallen but is excluded from bowler `wickets_taken`.
- **Async Commentary**: After PostgreSQL commits, `GroqAiService.generateAndPersistCommentaryAsync` generates a crisp <=22-word sentence via Groq (or `buildTemplateCommentary` fallback), updates `deliveries`, and broadcasts `type: "commentary"`.

### 5.3 Continuous Match Simulator
- `DataSeeder` seeds match `id = "demo"` (*Mumbai Mavericks `MMV` vs Bengaluru Blazers `BLZ`*, 20-over T20) with 22 players on startup if not already present.
- `MatchSimulationScheduler` runs `@Scheduled(fixedRateString = "${app.simulator.interval-ms:3000}", initialDelayString = "${app.simulator.initial-delay-ms:8000}")` guarded by an `AtomicBoolean tickInProgress` to prevent overlapping ticks.
- **Infinite Loop**: When innings 1 finishes, status transitions to `INNINGS_BREAK`, then seamlessly starts innings 2 chasing `runs + 1`. When innings 2 finishes (`COMPLETED`), the next tick increments `cycle`, resets player stats and innings to 1, and continues forever while keeping `seq` strictly monotonic.

### 5.4 WebSocket Real-Time Architecture
- Raw Spring WebSocket (`TextWebSocketHandler`) at `/ws?matchId=<id>&since=<seq>`.
- Uses `ConcurrentWebSocketSessionDecorator(2000ms, 128KB)` and a dedicated `wsBroadcastExecutor` (2–4 threads) to drain per-client `inboundBalls` and `inboundGeneric` queues without blocking the simulator thread.
- Heartbeat: Frontend sends `"ping"` every 25 seconds; backend replies `{"type":"pong"}`.

### 5.5 Reconnection & Missed-Ball Recovery
1. Client tracks `lastSeqRef` and `seenSeqsRef` in `useMatchStream.js`.
2. On disconnect, client reconnects with exponential backoff (`min(8000, 1000 * 1.5^attempt)` ms) to `/ws?matchId=demo&since=<lastSeq>`.
3. Server registers the session in `replaying = true` state **before** querying `deliveries WHERE match_id = ? AND seq > since` (bounded to `MAX_REPLAY_BALLS = 200`).
4. Any live ball committed while the DB query runs is buffered in `liveBuffer`, then drained in ascending `seq` order under `client.lock`, skipping duplicates and healing any `(lastSentSeq + 1 .. seq - 1)` gap from PostgreSQL.

### 5.6 Fan Predictions & Leaderboard
- Authenticated fans predict total runs for an upcoming over using 3 buckets: `0-5`, `6-10`, `11+`.
- **Over Locking**: `PredictionService.placePrediction` acquires `PESSIMISTIC_WRITE` on `matches` and rejects if `status != LIVE`, `targetOver < currentOver`, or `deliveries` already exist for `(matchId, cycle, innings, targetOver)` (`HTTP 409 OVER_LOCKED`).
- **Once-Only Scoring**: On the 6th legal ball of an over, `PredictionService.scoreCompletedOver` inserts an idempotency record into `over_scoring_log` (`UNIQUE(match_id, cycle, innings, over_number)`).
  - Exact bucket match: **10 points**
  - Adjacent bucket (`|predIdx - actualIdx| == 1`): **3 points**
  - Non-adjacent: **0 points**
- **Leaderboard**: Ranked by `totalPoints DESC, exactHits DESC, predictionsCount ASC`, broadcast live via WebSocket `type: "leaderboard"`.

### 5.7 Fan Chat
- Authenticated fans post messages (`POST /api/matches/{id}/chat`, max 500 chars).
- **Rate Limiting**: `ChatRateLimiter` enforces a sliding window of **5 messages per 10 seconds** per user (`HTTP 429` with `Retry-After` header).
- **Two-Tier Moderation**: `LocalModerationService` regex check runs first, followed by Groq moderation (`HIGH` priority). Blocked messages return `HTTP 422` (`moderated: true`).
- **Persistence & Broadcast**: Saved to `chat_messages` and broadcast via WebSocket `type: "chat"` strictly `afterCommit`.

### 5.8 AI Match Centre (Ask the Match)
- `POST /api/matches/{id}/ask` accepts natural-language questions (e.g., *"Who is the top scorer?"*, *"How many extras?"*, *"What is the run rate?"*).
- `MatchStatsService` computes cycle-scoped SQL `GROUP BY` aggregations directly from `deliveries`.
- `MatchQueryAiService` first resolves an authoritative `VerifiedAnswer` from SQL, checks an out-of-scope pattern list (weather, net worth, future winner, etc. → strict refusal `"I cannot answer that from the available match records."`), and—when Groq is configured—asks Groq to phrase the answer using the pre-computed JSON snapshot, verifying all required player names and numbers via `passesFactCheck()`.

### 5.9 User Authentication & Authorization
- Stateless **HS256 JWT** (`jjwt 0.12.6`) with **BCrypt (strength 10)** password hashing.
- Public `POST /api/auth/signup` **always** assigns `Role.FAN`.
- `Role.ADMIN` is only seeded at startup via `ADMIN_EMAIL` / `ADMIN_PASSWORD` environment variables (`DataSeeder`) and is required for `POST /api/matches/{id}/simulate`.

---

## 6. Technology Stack

| Layer | Technologies |
|---|---|
| **Frontend** | React 18.3.1, Vite 6.0.7, Tailwind CSS 3.4.17, React Router 6.28.1, Axios 1.7.9, Lucide React 0.469.0 |
| **Backend** | Java 22, Spring Boot 3.4.2 (Web, WebSocket, Data JPA, Security, Validation), Maven 3.9 |
| **Database & Migrations** | PostgreSQL (Neon in production, H2 PostgreSQL mode for tests), Flyway (`flyway-core`, `flyway-database-postgresql`), HikariCP |
| **Security** | Spring Security (Stateless), JJWT 0.12.6 (HS256), BCrypt(10) |
| **AI Integration** | Groq Chat Completions API (`openai/gpt-oss-20b` via `java.net.http.HttpClient`) + deterministic SQL/template fallbacks |
| **Deployment** | Vercel (Frontend SPA + CDN), Render (Backend Docker container), Neon (Managed PostgreSQL) |

---

## 7. Project Directory Structure

```text
KrikbuzzLive/
├── backend/
│   ├── src/main/java/com/krikbuzzlive/
│   │   ├── config/          # AppProperties, AsyncConfig, DataSeeder, WebSocketConfig
│   │   ├── controller/      # Auth, Match, Prediction, Chat, Ask, Health controllers
│   │   ├── dto/             # Request/Response records & DTOs
│   │   ├── entity/          # JPA entities (User, Match, MatchPlayer, Delivery, Prediction, OverScoringLog, ChatMessage)
│   │   ├── exception/       # GlobalExceptionHandler, ApiException, ModerationException, RateLimitException
│   │   ├── repository/      # Spring Data JPA repositories & SQL aggregations
│   │   ├── security/        # SecurityConfig, JwtService, JwtAuthenticationFilter, UserPrincipal
│   │   ├── service/         # Simulation, Stats, Broadcaster, Prediction, Chat, GroqAI, QueryAI, RateLimiters
│   │   └── websocket/       # MatchWebSocketHandler, MatchHandshakeInterceptor
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   ├── application-test.yml
│   │   └── db/migration/V1__init.sql
│   ├── src/test/java/com/krikbuzzlive/   # 9 JUnit 5 test suites (39 tests)
│   ├── Dockerfile           # Multi-stage JDK 22 build -> Alpine JRE 22 runtime (160m heap cap)
│   └── pom.xml
├── frontend/
│   ├── src/
│   │   ├── components/      # LiveScoreboard, CommentaryFeed, ScorecardPanel, PredictionPanel, LeaderboardPanel, FanChatPanel, AskMatchPanel, Navbar, AuthModal, StatusBadge, EmptyState
│   │   ├── context/         # AuthContext.jsx
│   │   ├── hooks/           # useMatchStream.js (hydration + WS reconnect/replay)
│   │   ├── lib/             # api.js (Axios + JWT interceptor + WS URL normalizer)
│   │   └── pages/           # DashboardPage.jsx, MatchesPage.jsx, LoginPage.jsx, SignupPage.jsx
│   ├── vercel.json
│   └── package.json
├── docs/                    # Supporting design notes (api-contract, architecture, checklist, database-design)
├── scripts/
│   └── ws-load-test.mjs     # Node.js 50-client WebSocket load & replay verifier
├── .env.example             # Root environment template
├── ARCHITECTURE.md          # Detailed technical architecture & Mermaid diagrams
├── WALKTHROUGH_PREPARATION.md # 20-minute walkthrough script & 30+ Q&A
└── README.md
```

---

## 8. System Architecture Overview

```mermaid
flowchart LR
    Client["Fan / Admin Browser<br/>React 18 + Vite + Tailwind"]
    REST["REST Controllers<br/>Spring Security + HS256 JWT"]
    WS["WebSocket Hub<br/>/ws?matchId=demo&since=N"]
    Sim["MatchSimulationScheduler<br/>@Scheduled 3000ms"]
    SimSvc["MatchSimulationService<br/>PESSIMISTIC_WRITE + seq"]
    Broadcaster["MatchWebSocketBroadcaster<br/>Replay + Buffer + FIFO + GapHeal"]
    Stats["MatchStatsService<br/>SQL GROUP BY on deliveries"]
    AI["GroqAiService + RateLimiter<br/>Fallback: SQL & Templates"]
    DB[("Neon PostgreSQL<br/>7 Flyway-managed tables")]
    Groq["Groq Cloud API<br/>openai/gpt-oss-20b"]

    Client -->|HTTPS + Bearer JWT| REST
    Client <-->|WSS| WS
    WS --> Broadcaster
    Sim --> SimSvc
    REST --> SimSvc
    REST --> Stats
    REST --> AI
    SimSvc -->|afterCommit| Broadcaster
    SimSvc -->|afterCommit Async| AI
    SimSvc --> DB
    Stats --> DB
    Broadcaster -->|Replay & GapHeal| DB
    AI -->|HTTPS| Groq
```

See [ARCHITECTURE.md](ARCHITECTURE.md) for detailed sequence, state, ER, and concurrency diagrams.

---

## 9. Database Architecture & Tables

Schema managed by Flyway (`backend/src/main/resources/db/migration/V1__init.sql`) with Hibernate `ddl-auto: validate`:

| Table | Role | Key Constraints |
|---|---|---|
| `users` | Fans (`FAN`) and env-seeded admins (`ADMIN`) | `PK(id)`, `UNIQUE(email)` |
| `matches` | Match metadata, live score state, `cycle`, `innings`, `last_seq`, active player IDs | `PK(id)` |
| `match_players` | 22-player squad per match (`team_short`, `batting_order`) | `PK(id)`, `FK(match_id) ON DELETE CASCADE` |
| `deliveries` | Immutable append-only ball log (single source of truth) | `PK(id)`, `UNIQUE(match_id, seq)`, `INDEX(match_id, cycle, innings, over_number)` |
| `predictions` | Fan over-bucket predictions (`0-5`, `6-10`, `11+`) | `PK(id)`, `UNIQUE(match_id, user_id, cycle, innings, over_number)` |
| `over_scoring_log` | Idempotency ledger guaranteeing each over scores once | `PK(id)`, `UNIQUE(match_id, cycle, innings, over_number)` |
| `chat_messages` | Moderated fan chat history | `PK(id)`, `INDEX(match_id, created_at DESC)` |

---

## 10. API Documentation

### HTTP REST Endpoints

| Method | Endpoint | Auth | Purpose | Actual Response Behaviour |
|---|---|---|---|---|
| `GET` | `/api/health` | Public | Health & readiness probe | `200 OK` with `status` (`UP`/`DEGRADED`), `database`, `simulatorRunning`, `activeMatches`, `aiConfigured`, `connectedWsClients`, `timestamp` |
| `POST` | `/api/auth/signup` | Public | Register a new `FAN` account | `201 Created` with `{token, user}`; `409 EMAIL_EXISTS` on duplicate email |
| `POST` | `/api/auth/login` | Public | Authenticate user | `200 OK` with `{token, user}`; `401 INVALID_CREDENTIALS` on bad password |
| `GET` | `/api/auth/me` | JWT | Get current authenticated user | `200 OK` with `UserDto` (`id`, `email`, `name`, `role`) |
| `GET` | `/api/matches` | Public | List all matches | `200 OK` with `List<MatchSummaryDto>` |
| `GET` | `/api/matches/{id}` | Public | Full match detail, SQL scorecard, recent 30 balls | `200 OK` with `MatchDetailDto`; `404 MATCH_NOT_FOUND` |
| `GET` | `/api/matches/{id}/balls` | Public | Catch-up deliveries (`?since=0`, max 200) | `200 OK` with `BallsResponseDto` (`balls` in ascending `seq` order) |
| `POST` | `/api/matches/{id}/simulate` | `ADMIN` JWT | Manually simulate `count` balls (optional body) | `200 OK` with `SimulateResponseDto`; `403 FORBIDDEN` for `FAN` |
| `POST` | `/api/matches/{id}/predictions` | JWT | Submit next-over prediction (`overNumber`, `bucket`) | `201 Created` with `PredictionDto`; `409 OVER_LOCKED` / `DUPLICATE_PREDICTION` / `INNINGS_NOT_OPEN` |
| `GET` | `/api/matches/{id}/predictions/me` | JWT | Current user's predictions for match | `200 OK` with `List<PredictionDto>` |
| `GET` | `/api/matches/{id}/leaderboard` | Public | Match prediction leaderboard | `200 OK` with `List<LeaderboardEntryDto>` |
| `GET` | `/api/matches/{id}/chat` | Public | Recent chat messages (`?limit=50`, max 100) | `200 OK` with `List<ChatMessageDto>` (oldest-to-newest) |
| `POST` | `/api/matches/{id}/chat` | JWT | Post moderated chat message | `201 Created` with `ChatMessageDto`; `422` if moderated; `429` + `Retry-After` if >5 msgs/10s |
| `POST` | `/api/matches/{id}/ask` | Public | Ask the Match AI (`{"question": "..."}`) | `200 OK` with `AskResponseDto` (`answer`, `grounded`, `aiPowered`, `sources`, `timestamp`) |

### WebSocket Protocol

- **Endpoint**: `ws://<host>/ws?matchId=<id>&since=<seq>` (production: `wss://krikbuzzlive-uc2s.onrender.com/ws?matchId=demo&since=<seq>`)
- **Authentication**: Public (origin-checked against `CORS_ALLOWED_ORIGINS`)
- **Heartbeat**: Client sends `"ping"` -> Server replies `{"type":"pong"}`
- **Server-to-Client Events**:
  - `ball`: `{"type":"ball","matchId":"demo","seq":17658,"replayed":false,"ball":{...DeliveryDto},"match":{...MatchSummaryDto}}` (`match` included on live broadcasts, omitted on replayed historical frames)
  - `commentary`: `{"type":"commentary","matchId":"demo","seq":17658,"commentary":"...","commentarySource":"GROQ|TEMPLATE_FALLBACK"}`
  - `chat`: `{"type":"chat","matchId":"demo","message":{...ChatMessageDto}}`
  - `leaderboard`: `{"type":"leaderboard","matchId":"demo","scoredOver":3,"actualRuns":8,"actualBucket":"6-10","leaderboard":[...]}`

---

## 11. Environment Variables

Templates are provided in [`.env.example`](.env.example), [`backend/.env.example`](backend/.env.example), and [`frontend/.env.example`](frontend/.env.example). **Never commit `.env` or real secrets.**

| Variable | Service | Description | Safe Example Value |
|---|---|---|---|
| `DB_URL` | Backend | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/krikbuzzlive` |
| `DB_USERNAME` | Backend | PostgreSQL username | `postgres` |
| `DB_PASSWORD` | Backend | PostgreSQL password | `your_postgres_password` |
| `JWT_SECRET` | Backend | HS256 signing secret (>=32 bytes, required outside `test`) | `replace-with-at-least-32-character-random-secret-key` |
| `JWT_EXPIRATION_MS` | Backend | JWT lifetime in milliseconds | `86400000` |
| `ADMIN_EMAIL` | Backend | Optional env-seeded `ADMIN` email | `admin@krikbuzzlive.local` |
| `ADMIN_PASSWORD` | Backend | Optional env-seeded `ADMIN` password | `ReplaceWithStrongAdminPass1!` |
| `ADMIN_NAME` | Backend | Optional env-seeded `ADMIN` display name | `Match Admin` |
| `GROQ_API_KEY` | Backend | Groq API key (omit for deterministic fallback) | `gsk_your_key_here` |
| `GROQ_MODEL` | Backend | Groq model ID | `openai/gpt-oss-20b` |
| `GROQ_BASE_URL` | Backend | Groq OpenAI-compatible base URL | `https://api.groq.com/openai/v1` |
| `GROQ_TIMEOUT_MS` | Backend | HTTP timeout for Groq calls (ms) | `8000` |
| `GROQ_MAX_RPM` | Backend | Shared requests-per-minute cap | `10` |
| `GROQ_RESERVED_INTERACTIVE_SLOTS` | Backend | RPM slots reserved for Ask & Moderation | `2` |
| `GROQ_COMMENTARY_MIN_INTERVAL_MS` | Backend | Minimum ms between AI commentary calls | `15000` |
| `GROQ_MAX_RETRIES` | Backend | Retries on `HIGH` priority 429s | `2` |
| `GROQ_BASE_BACKOFF_MS` | Backend | Exponential backoff base (ms) | `1000` |
| `GROQ_MAX_BACKOFF_MS` | Backend | Exponential backoff cap (ms) | `10000` |
| `GROQ_MAX_COOLDOWN_MS` | Backend | Max global 429 cooldown (ms) | `60000` |
| `SIMULATOR_ENABLED` | Backend | Enable 3s `demo` match scheduler | `true` |
| `SIMULATOR_INTERVAL_MS` | Backend | Simulator tick interval (ms) | `3000` |
| `CORS_ALLOWED_ORIGINS` | Backend | Comma-separated allowed REST & WS origins | `http://localhost:5173,http://127.0.0.1:5173` |
| `MODERATION_FAIL_CLOSED` | Backend | Return 503 if Groq moderation fails (`false` = local fallback) | `false` |
| `VITE_API_BASE_URL` | Frontend | Backend REST base URL | `http://localhost:8080` |
| `VITE_WS_BASE_URL` | Frontend | Backend WebSocket base URL | `ws://localhost:8080` |

---

## 12. Local Setup & Installation

### Prerequisites
- **Java 22** (JDK 22)
- **Apache Maven 3.9+**
- **Node.js 22+** and **npm**
- **PostgreSQL 15+** (Neon PostgreSQL in production)

### Database Setup
Create the local database; Flyway automatically applies `V1__init.sql` on backend startup:
```sql
CREATE DATABASE krikbuzzlive;
```

### Local Backend Setup (PowerShell)
```powershell
cd backend
$env:DB_URL="jdbc:postgresql://localhost:5432/krikbuzzlive"
$env:DB_USERNAME="postgres"
$env:DB_PASSWORD="your_postgres_password"
$env:JWT_SECRET="replace-with-at-least-32-character-random-secret-key"
$env:SIMULATOR_ENABLED="true"
mvn spring-boot:run
```
Backend starts on `http://localhost:8080`. Verify with `GET http://localhost:8080/api/health`.

### Local Frontend Setup
```powershell
cd frontend
npm install
npm run dev
```
Frontend starts on `http://localhost:5173` (Vite proxies `/api` and `/ws` to `http://localhost:8080`).

---

## 13. Testing & Verification Results

### Automated Backend Tests (`mvn clean test`)
Executed against H2 in PostgreSQL compatibility mode (`test` profile):
- **Total Tests**: **39 passed, 0 failed, 0 errors, 0 skipped** (Total time: 55.989 s)
- Breakdown by suite:
  - `AskTheMatchAuditIntegrationTest`: 5 passed
  - `GroqAiServiceTest`: 4 passed
  - `GroqRateLimiterAndRetryTest`: 6 passed
  - `JwtServiceTest`: 5 passed
  - `KrikbuzzIntegrationTest`: 7 passed
  - `MatchSimulationSchedulerTest`: 6 passed
  - `MemorySafetyUnitTest`: 3 passed
  - `PredictionScoringUnitTest`: 2 passed
  - `WebSocketConcurrencyTest`: 1 passed (50/50 WS clients received `seq` #13..#17 in 106 ms; 0 gaps, 0 duplicates, 0 out-of-order)

### Frontend Production Build (`npm run build`)
- `vite build` succeeded in **10.89 s** (`1658 modules transformed`, `dist/index.html` 0.85 kB, CSS 27.35 kB, JS 301.43 kB).

### Public Production Verification (24 Dec 2026)
- `GET https://krikbuzzlive-uc2s.onrender.com/api/health` → **HTTP 200** (`status: "UP"`, `database: "UP"`, `simulatorRunning: true`, `aiConfigured: true`)
- `GET https://krikbuzzlive-uc2s.onrender.com/api/matches` → **HTTP 200** (`id: "demo"`, `status: "LIVE"`, `cycle: 71`, `lastSeq: 17490`)
- `GET https://krikbuzzlive-uc2s.onrender.com/api/matches/demo` → **HTTP 200** (complete batting/bowling scorecard and recent balls)
- `GET https://krikbuzzlive-uc2s.onrender.com/api/matches/demo/balls?since=17485` → **HTTP 200** (ordered catch-up deliveries)
- `GET https://krikbuzzlive-uc2s.onrender.com/api/matches/demo/leaderboard` → **HTTP 200** (3 ranked fans)
- `GET https://krikbuzzlive-uc2s.onrender.com/api/matches/demo/chat?limit=5` → **HTTP 200** (persisted fan messages)
- `POST https://krikbuzzlive-uc2s.onrender.com/api/matches/demo/ask` → **HTTP 200** (`grounded: true`, SQL-verified answer returned)
- `WSS wss://krikbuzzlive-uc2s.onrender.com/ws?matchId=demo&since=17488` → Connected in **668 ms**, replayed `seq` 17489–17657 (`replayed: true`), responded `pong` to `ping`, and streamed live deliveries (`seq` 17658, 17660 with `replayed: false`) at ~3 s intervals.
- `GET https://krikbuzz-live-rouge.vercel.app` → **HTTP 200 OK**

---

## 14. Production Build & Deployment Architecture

- **Frontend (Vercel)**: `frontend/vercel.json` configures SPA rewrites (`/(.*) -> /index.html`) and immutable asset caching. Configured with `VITE_API_BASE_URL` and `VITE_WS_BASE_URL` pointing to Render.
- **Backend (Render)**: Built via `backend/Dockerfile` (multi-stage Maven + JDK 22 build, extracted flat JARs, Alpine JRE 22 runtime, non-root `appuser`, `-Xmx160m` heap cap for 512 MiB Render container).
- **Database (Neon PostgreSQL)**: Serverless PostgreSQL with SSL JDBC connection and HikariCP pool capped at 5 connections.

---

## 15. Demo Account & Test Login Instructions

- **Fan Account**: Click **Sign up** at `/signup` on https://krikbuzz-live-rouge.vercel.app and register with any email, name, and password (8+ characters, uppercase, lowercase, digit). Public signup always creates a `FAN` account.
- **Admin Account**: No hardcoded admin credentials exist in source control. If testing `POST /api/matches/{id}/simulate` locally, set `ADMIN_EMAIL` and `ADMIN_PASSWORD` in your environment before starting the backend.

---

## 16. Security & Reliability

- Passwords hashed with `BCryptPasswordEncoder(10)`.
- HS256 JWT requires a >=32-byte `JWT_SECRET` outside the `test` profile (fails fast on startup if missing).
- Strict CORS and WebSocket origin allow-lists via `CORS_ALLOWED_ORIGINS`.
- `PESSIMISTIC_WRITE` row locks on `matches` prevent race conditions between live ball simulation and prediction over-locking.
- `over_scoring_log` unique constraint guarantees each over is scored strictly once.
- Slow WebSocket clients are disconnected if their outbound queue exceeds `200` ball events or `100` generic events, protecting server memory.

---

## 17. AI Usage Disclosure

In accordance with AccioJob submission guidelines:
- **AI Assistance During Development**: AI coding assistants were used to accelerate boilerplate generation (Spring Boot DTOs, Flyway SQL migration structure, Tailwind component layouts, JUnit test scaffolding, and technical documentation formatting).
- **Manual Review, Testing & Understanding**: All core concurrency logic (`MatchWebSocketBroadcaster` replay/gap-healing, `MatchSimulationService` pessimistic locking and `afterCommit` hooks, `PredictionService` once-only scoring, `GroqRateLimiter`, and `MatchQueryAiService` SQL grounding & fact-check guard) was reviewed, tested with 39 automated tests + a 50-client load script, and verified against live Neon PostgreSQL, Render, and Vercel deployments.
- **Runtime AI & Fallback**: At runtime, KRIKBUZZ LIVE integrates Groq (`openai/gpt-oss-20b`) for ball commentary, grounded Q&A, and chat moderation. When Groq is unconfigured, rate-limited (`HTTP 429`), or fails factual verification, the backend transparently falls back to deterministic template commentary, SQL `GROUP BY` answers, and `LocalModerationService` regex filtering.

---

## 18. Known Limitations

1. **Render Free Tier Cold Starts**: Render's free container spins down after inactivity; the first request after sleep can take ~30–50 seconds.
2. **Groq Free-Tier RPM Limits**: Under heavy traffic, `GroqRateLimiter` (default 10 RPM) and `429` cooldowns trigger deterministic SQL/template fallbacks (`aiPowered: false` or `TEMPLATE_FALLBACK`) so live gameplay never stalls.
3. **Single-Instance In-Memory WebSocket Rooms**: `MatchWebSocketBroadcaster` stores active sessions in `ConcurrentHashMap` memory. Horizontal scaling across multiple backend instances would require an external pub/sub broker (e.g., Redis Pub/Sub).
4. **In-Memory Chat Rate Limiter**: `ChatRateLimiter` tracks sliding windows in local JVM memory per instance.
5. **Simulated Match Data**: The `demo` match uses a weighted `SecureRandom` ball outcome generator rather than an external live cricket feed.

---

## 19. Future Enhancements

- External pub/sub (Redis) + sticky sessions for multi-instance WebSocket horizontal scaling.
- Real-time cricket data provider adapter alongside the continuous `demo` simulator.
- Admin dashboard for managing multiple concurrent matches and viewing moderation/AI telemetry.
- Extended over-by-over Manhattan/Worm charts and player wagon wheels.
