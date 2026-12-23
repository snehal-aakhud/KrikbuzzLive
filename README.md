# KRIKBUZZ LIVE — Live Cricket Match Centre with AI

A real-time cricket match centre built with **React 18 + Vite + Tailwind CSS**, **Java 22 + Spring Boot 3.4.2**, **PostgreSQL 17**, **Spring WebSocket**, and **Groq AI** (`llama-3.1-8b-instant`).

See [ARCHITECTURE.md](ARCHITECTURE.md) for the system diagram, database schema, WebSocket replay protocol, prediction scoring matrix, AI grounding mechanism, trade-offs, and 100,000-fan scaling plan.

## Features Implemented & Current Status

| Module | Feature | Verification Status |
|---|---|---|
| **M1 Auth** | Signup (`{email, password, name}`), Login (`{email, password}`), `{token, user}`, BCrypt(10), HS256 JWT, `FAN`/`ADMIN` RBAC, public signup locked to `FAN` | Verified in `KrikbuzzIntegrationTest` |
| **M2 Live Feed** | Always-live `demo` match (3s scheduler), `PESSIMISTIC_WRITE` monotonic `seq`, legal-ball overs/run rate, extras (wides & no-balls), wickets & run-outs, innings/cycle rollover, SQL-aggregated scorecard | Verified in H2 PostgreSQL-mode tests; **live PostgreSQL 17 boot pending local DB password** |
| **M3 Realtime** | `/ws?matchId=demo&since=<seq>`, commit-before-broadcast, `type=ball` + integer `seq`, replay + live buffer + per-client FIFO drain + gap healing | Verified with **50 simultaneous WS clients** in `WebSocketConcurrencyTest` (**80 ms**, 0 gaps, 0 dupes, 0 out-of-order) and external script `scripts/ws-load-test.mjs` |
| **M4 Predictions** | Buckets `0-5`, `6-10`, `11+`, row-locked over locking, DB unique constraint, once-only scoring (`over_scoring_log`, 10/3/0), live leaderboard | Verified in `PredictionScoringUnitTest` & `KrikbuzzIntegrationTest` |
| **M5 Chat** | Match-specific persisted chat, post-commit WS broadcast, sliding-window rate limit (**5 msgs / 10s** → `HTTP 429`), moderation (`HTTP 422`) | Verified with local guard & rate limit in `KrikbuzzIntegrationTest`; **live Groq moderation pending `GROQ_API_KEY`** |
| **M6 AI** | Async ball commentary, grounded `POST /api/matches/{id}/ask` using SQL `GROUP BY` on `deliveries` + LLM fact-check guard, strict refusal for unsupported questions | Verified with SQL tests & mocked LLM hallucination guard in `AskTheMatchAuditIntegrationTest`; **live Groq API call pending `GROQ_API_KEY`** |
| **M7 Product** | Responsive dark sports dashboard, loading/error/empty states, keyboard `Escape` modal dismissal, `:focus-visible` outlines, ARIA landmarks/roles/labels/`aria-live` | Production build verified (`npm run build`); manual browser/screen-reader sweep pending live server boot |

## Project Structure

```text
KrikbuzzLive/
├── backend/              # Java 22 + Spring Boot 3.4.2 + Maven + Flyway + JPA + WebSocket
├── frontend/             # React 18 + Vite + Tailwind CSS + Axios + React Router
├── scripts/
│   └── ws-load-test.mjs  # External 50-client Node.js WebSocket load & integrity tester
├── docs/
│   ├── api-contract.md
│   ├── architecture.md
│   ├── checklist.md
│   └── database-design.md
├── ARCHITECTURE.md       # Complete system architecture & 100k scaling plan
├── .env.example          # Environment variable template (never commit .env)
├── .gitignore
└── README.md
```

## Prerequisites

- **Java 22** (`jdk-22`)
- **Apache Maven 3.9+**
- **Node.js 22+** and **npm** (Node 22+ includes built-in `WebSocket` used by `scripts/ws-load-test.mjs`)
- **PostgreSQL 15+** (tested/targeted for PostgreSQL 17)
- Optional (required for live LLM output): **Groq API Key**

## Environment Configuration (`.env.example`)

Copy `.env.example` to `.env` (never commit real secrets) or export variables directly in your shell:

| Variable | Description | Default |
|---|---|---|
| `DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/krikbuzzlive` |
| `DB_USERNAME` | PostgreSQL username | `postgres` |
| `DB_PASSWORD` | PostgreSQL password | *(required)* |
| `JWT_SECRET` | 32+ char random secret for HS256 JWT signing | *(ephemeral CSPRNG key if unset — tokens invalidate on restart)* |
| `ADMIN_EMAIL` | Optional seeded `ADMIN` account email | *(none)* |
| `ADMIN_PASSWORD` | Optional seeded `ADMIN` password | *(none)* |
| `ADMIN_NAME` | Display name for seeded admin | `Match Admin` |
| `GROQ_API_KEY` | Groq API key (**backend only — never expose to frontend**) | *(empty → deterministic grounded fallback)* |
| `GROQ_MODEL` | Groq model ID | `llama-3.1-8b-instant` |
| `GROQ_BASE_URL` | Groq OpenAI-compatible base URL | `https://api.groq.com/openai/v1` |
| `GROQ_TIMEOUT_MS` | Groq HTTP request timeout (ms) | `8000` |
| `SIMULATOR_ENABLED` | Enable continuous demo delivery scheduler | `true` |
| `SIMULATOR_INTERVAL_MS` | Milliseconds between deliveries | `3000` |
| `CORS_ALLOWED_ORIGINS` | Allowed REST & WebSocket origins (comma-separated) | `http://localhost:5173,http://127.0.0.1:5173` |
| `MODERATION_FAIL_CLOSED` | If `true`, return `503` when Groq moderation is unreachable | `false` |
| `VITE_API_BASE_URL` | Frontend production REST base URL | *(empty → same-origin / Vite proxy)* |
| `VITE_WS_BASE_URL` | Frontend production WS base URL | *(empty → derived from `window.location`)* |

## Setup & Local Run

### 1. Create PostgreSQL Database

```sql
CREATE DATABASE krikbuzzlive;
```

Flyway runs `backend/src/main/resources/db/migration/V1__init.sql` automatically on startup; Hibernate validates schema (`ddl-auto: validate`).

### 2. Start Backend (PowerShell)

```powershell
$env:DB_URL="jdbc:postgresql://localhost:5432/krikbuzzlive"
$env:DB_USERNAME="postgres"
$env:DB_PASSWORD="your_postgres_password"
$env:JWT_SECRET="replace-with-a-strong-32-char-random-secret-key"
$env:ADMIN_EMAIL="admin@krikbuzzlive.local"
$env:ADMIN_PASSWORD="StrongAdminPass1"
$env:GROQ_API_KEY="gsk_your_groq_key"   # required for live LLM output

cd backend
mvn spring-boot:run
```

Backend runs on `http://localhost:8080`. Health check: `GET http://localhost:8080/api/health` (check `database: "UP"` and `aiConfigured: true`).

### 3. Start Frontend

```powershell
cd frontend
npm install
npm run dev
```

Frontend runs on `http://localhost:5173` (proxying `/api` and `/ws` to `http://localhost:8080`).

## Test Login Instructions

No default hardcoded admin password is embedded in source code or committed to Git.

- **Fan account (public signup)**: Open `/signup` (or click **Sign up** in the header) and register any email with a password containing 8+ chars, uppercase, lowercase, and a digit. All public signups receive role **`FAN`**.
- **Admin account (for `POST /api/matches/{id}/simulate` / "Bowl Ball" button)**: Set `ADMIN_EMAIL` and `ADMIN_PASSWORD` in the backend environment before startup. `DataSeeder` creates the `ADMIN` account automatically on boot if it does not already exist. Log in with those exact values at `/login`.

## Automated Test Results

Latest verified run (H2 in PostgreSQL compatibility mode, `GROQ_API_KEY` unset):

```text
mvn -f backend/pom.xml test
- AskTheMatchAuditIntegrationTest : 5 passed, 0 failed, 0 errors
- KrikbuzzIntegrationTest         : 7 passed, 0 failed, 0 errors
- PredictionScoringUnitTest       : 2 passed, 0 failed, 0 errors
- WebSocketConcurrencyTest        : 1 passed, 0 failed, 0 errors
  (50/50 WS clients received seqs #13..#17 in 80 ms — 0 gaps, 0 duplicates, 0 out-of-order)
Total: 15 run, 0 failures, 0 errors, 0 skipped — BUILD SUCCESS

npm --prefix frontend run build
- 1,658 modules transformed -> dist/assets/index-D4KjmrfZ.js (300.77 kB | gzip 93.63 kB) — SUCCESS
```

### External 50-Client WebSocket Load Test

Once the backend is running against PostgreSQL, run:

```powershell
# Passive mode (observes live 3s simulator deliveries):
node scripts/ws-load-test.mjs --url ws://localhost:8080 --http http://localhost:8080 --match demo --clients 50 --balls 3 --replay 2

# Active trigger mode (requires ADMIN_EMAIL & ADMIN_PASSWORD):
node scripts/ws-load-test.mjs --trigger --clients 50 --balls 3 --replay 2
```

Script syntax was verified (`node --check scripts/ws-load-test.mjs`). **Not yet executed against a live PostgreSQL-backed server** because `DB_PASSWORD` is not configured in this environment.

## REST & WebSocket Contract Summary

- `GET /api/health`
- `POST /api/auth/signup` — `{email, password, name}` → `201 {token, user}`
- `POST /api/auth/login` — `{email, password}` → `200 {token, user}`
- `GET /api/matches`
- `GET /api/matches/{id}`
- `GET /api/matches/{id}/balls?since=0`
- `POST /api/matches/{id}/predictions` — Auth required (`0-5`, `6-10`, `11+`)
- `GET /api/matches/{id}/predictions/me` — Auth required
- `GET /api/matches/{id}/leaderboard`
- `GET /api/matches/{id}/chat?limit=50`
- `POST /api/matches/{id}/chat` — Auth required (5 msgs/10s → `429`, moderated → `422`)
- `POST /api/matches/{id}/ask` — `{ "question": "Who is the top scorer?" }`
- `POST /api/matches/{id}/simulate` — **ADMIN only** (`401` unauth, `403` FAN)
- `WS /ws?matchId=demo&since=<seq>`

See [docs/api-contract.md](docs/api-contract.md) for full request/response schemas.

## AI Tool Usage Log

| Phase | Tool / Model | How Used | Verification |
|---|---|---|---|
| Architecture & Scaffolding | Antigravity AI Assistant | Designed backend/frontend structure, Flyway schema (`V1__init.sql`), Spring Boot services, WebSocket handler, and React dashboard components | Reviewed, compiled with JDK 22 / Maven 3.9.16, built with Vite 6 |
| Ask the Match Audit & Fix | Antigravity AI Assistant | Replaced cached `match_players` lookups with SQL `GROUP BY` aggregations (`MatchStatsService` + `DeliveryRepository`), added innings/full-match scoping, regex intent guards, and LLM fact-check verification | Verified by `AskTheMatchAuditIntegrationTest` (5/5 passing) |
| Round 2 QA Audit | Antigravity AI Assistant | Hardened `MatchWebSocketBroadcaster` (FIFO drain + gap-healing), moved `ChatService` broadcast to `afterCommit`, row-locked `PredictionService`, enforced WS allowed origins, added ARIA/keyboard accessibility fixes, wrote `scripts/ws-load-test.mjs` and `ARCHITECTURE.md` | Verified by `mvn test` (15/15 passing), `npm run build` (pass), `node --check` (pass) |
| Runtime LLM Integration | Groq API (`llama-3.1-8b-instant`) | Async ball commentary, grounded Ask the Match phrasing, and chat content moderation (backend-only) | Live API verification pending `GROQ_API_KEY` |
