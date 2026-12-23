# KRIKBUZZ LIVE — Implementation Checklist

- [x] Workspace and toolchain inspection (Java 22, Maven 3.9.16, Node 24, PostgreSQL 17)
- [x] Architecture, database design, and API contract documentation
- [x] Backend Maven project setup (`backend/pom.xml`, `application.yml`, Flyway SQL migrations)
- [x] Authentication module (BCrypt, JWT, FAN/ADMIN roles, signup/login validation)
- [x] Live cricket match engine (`demo` auto-seed, continuous 3s simulator, legal balls/overs/run rate, extras, wickets, strike rotation, innings rollover)
- [x] Real-time WebSocket (`/ws?matchId=demo&since=<seq>`, persist-before-broadcast, replay + live buffer, dedup by `seq`, 50 concurrent client readiness)
- [x] Predictions & leaderboard (`0-5`, `6-10`, `11+`, over lock, DB unique constraint, once-only scoring 10/3/0)
- [x] Fan chat (persist, WS broadcast, 5 msgs / 10s rate limit, AI moderation with HTTP 422 & safe error handling)
- [x] Groq AI integration (async ball commentary, grounded `POST /api/matches/{id}/ask`, chat moderation, safe template/local fallbacks when key absent)
- [x] Admin-only `POST /api/matches/{id}/simulate`
- [x] Unit & integration tests (auth, match engine, WebSocket replay/dedup, 50-client concurrency, predictions/scoring, chat rate limit & moderation, Ask the Match grounding)
- [x] Frontend React + Vite + Tailwind + Axios + React Router dashboard (all 10 sections, responsive dark sports UI, loading/empty/error states)
- [x] Production build verification (`vite build` + `mvn test`)
- [ ] README & Git commits (PostgreSQL password required for live PG boot)
