# KRIKBUZZ LIVE — Live Cricket Match Centre with AI

A production-style, real-time cricket match centre built with **React + Vite + Tailwind CSS**, **Java 22 + Spring Boot 3**, **PostgreSQL 17**, **Spring WebSocket**, and **Groq AI**.

## Key Features

- **Always-Live Match Simulator (`matchId = demo`)**: Generates deliveries every 3 seconds continuously even when no client is connected. Persists every delivery in PostgreSQL with strictly increasing `seq` using row-level pessimistic locking (`SELECT ... FOR UPDATE`). Accurately tracks runs, wickets, legal balls, overs, run rate, extras (wides & no-balls), strike rotation, bowler changes, and seamless innings/cycle rollovers.
- **Gap-Free, Duplicate-Free WebSocket (`/ws?matchId=demo&since=<seq>`)**: Persists every delivery before broadcasting post-commit. Reconnecting clients receive missed deliveries in ascending `seq` order seamlessly merged with a live per-session buffer to prevent gaps or duplicates. Tested with **50 simultaneous WebSocket clients**.
- **Authentication & RBAC**: Signup (`{email, password, name}`) and Login (`{email, password}`) returning `{token, user}`. BCrypt password hashing, HMAC-SHA256 JWT tokens, strong password validation, and strict role separation (`FAN` always assigned on public signup; `ADMIN` required for `POST /api/matches/{id}/simulate`).
- **Over Predictions & Live Leaderboard**: Buckets `0-5`, `6-10`, `11+`. One prediction per user per over enforced by database unique constraint. Automatically locks once an over starts and scores strictly once (`over_scoring_log`): Exact = **10 pts**, Adjacent = **3 pts**, Other = **0 pts**.
- **AI-Moderated Fan Chat**: Persisted match-specific chat broadcast over WebSocket, rate-limited to **5 messages per user per 10 seconds** (`HTTP 429`), and moderated before saving (`HTTP 422` for abusive content). Handles Groq API outages safely with a local moderation guard.
- **Groq AI Integration (Backend Only)**:
  - Asynchronous ball-by-ball commentary (never delays WebSocket ball broadcasts).
  - Grounded `POST /api/matches/{id}/ask` retrieving real statistics from PostgreSQL first and refusing unsupported questions.
  - Chat content moderation.
  - Deterministic grounded fallbacks operate automatically when `GROQ_API_KEY` is not provided.

## Project Structure

```text
KrikbuzzLive/
├── backend/              # Java 22 + Spring Boot 3 + Maven + Flyway + JPA + WebSocket
├── frontend/             # React 18 + Vite + Tailwind CSS + Axios + React Router
├── docs/
│   ├── architecture.md
│   ├── database-design.md
│   ├── api-contract.md
│   └── checklist.md
├── .env.example
├── .gitignore
└── README.md
```

## Prerequisites

- **Java 22** (`jdk-22`)
- **Apache Maven 3.9+**
- **Node.js 20+** and **npm**
- **PostgreSQL 15+** (tested on PostgreSQL 17)
- Optional: **Groq API Key** (for live LLM commentary, Ask the Match phrasing, and LLM chat moderation)

## Environment Configuration

Copy `.env.example` to `.env` (never commit `.env`) and configure:

| Variable | Description | Default |
|---|---|---|
| `DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/krikbuzzlive` |
| `DB_USERNAME` | PostgreSQL user | `postgres` |
| `DB_PASSWORD` | PostgreSQL password | *(required)* |
| `JWT_SECRET` | 32+ char random secret for HS256 JWT signing | *(ephemeral CSPRNG key if unset)* |
| `ADMIN_EMAIL` | Optional seeded admin account email | *(none)* |
| `ADMIN_PASSWORD` | Optional seeded admin password | *(none)* |
| `GROQ_API_KEY` | Optional Groq API key (backend only) | *(grounded fallback active if unset)* |
| `GROQ_MODEL` | Groq chat model | `llama-3.1-8b-instant` |
| `SIMULATOR_INTERVAL_MS` | Delivery generation interval (ms) | `3000` |
| `CORS_ALLOWED_ORIGINS` | Allowed frontend origins | `http://localhost:5173,http://127.0.0.1:5173` |

## Quick Start

### 1. Create PostgreSQL Database

```sql
CREATE DATABASE krikbuzzlive;
```

Flyway automatically creates all tables, indexes, and unique constraints on backend startup (`backend/src/main/resources/db/migration/V1__init.sql`).

### 2. Run Backend (PowerShell)

```powershell
$env:DB_URL="jdbc:postgresql://localhost:5432/krikbuzzlive"
$env:DB_USERNAME="postgres"
$env:DB_PASSWORD="your_postgres_password"
$env:JWT_SECRET="replace-with-a-strong-32-char-random-secret-key"
$env:ADMIN_EMAIL="admin@krikbuzzlive.local"
$env:ADMIN_PASSWORD="StrongAdminPass1"
$env:GROQ_API_KEY=""   # optional

cd backend
mvn spring-boot:run
```

Backend runs on `http://localhost:8080`. Health check: `GET http://localhost:8080/api/health`.

### 3. Run Frontend

```powershell
cd frontend
npm install
npm run dev
```

Frontend runs on `http://localhost:5173` (proxying `/api` and `/ws` to `localhost:8080`).

## Running Tests

```powershell
cd backend
mvn test
```

Tests verify:
- Health endpoint & database connectivity
- Auth signup/login, BCrypt, weak password rejection, and privilege escalation prevention (`role: ADMIN` ignored on public signup)
- Admin-only `POST /api/matches/demo/simulate` (`401` unauth, `403` FAN, `200` ADMIN)
- Prediction uniqueness, over locking, once-only idempotent scoring (`10/3/0`), and leaderboard ranking
- Chat moderation (`422` blocked) and rate limiting (`429` on 6th message within 10s)
- Ask the Match grounding and refusal for unsupported questions
- WebSocket replay (`since=<seq>`) + live streaming without gaps or duplicates
- **50 simultaneous WebSocket clients** receiving live deliveries within ~1 second

## API Contract Summary

- `GET /api/health`
- `POST /api/auth/signup` — `{email, password, name}` → `{token, user}`
- `POST /api/auth/login` — `{email, password}` → `{token, user}`
- `GET /api/matches`
- `GET /api/matches/{id}`
- `GET /api/matches/{id}/balls?since=0`
- `POST /api/matches/{id}/predictions` — Auth required
- `GET /api/matches/{id}/predictions/me` — Auth required
- `GET /api/matches/{id}/leaderboard`
- `GET /api/matches/{id}/chat?limit=50`
- `POST /api/matches/{id}/chat` — Auth required (5 msgs/10s, moderated)
- `POST /api/matches/{id}/ask` — `{ "question": "Who is the top scorer?" }`
- `POST /api/matches/{id}/simulate` — **ADMIN only**
- `WS /ws?matchId=demo&since=<seq>`

See [docs/api-contract.md](docs/api-contract.md), [docs/architecture.md](docs/architecture.md), and [docs/database-design.md](docs/database-design.md) for full details.
