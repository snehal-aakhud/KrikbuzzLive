# KRIKBUZZ LIVE — REST & WebSocket API Contract

Base URL: `http://localhost:8080`
WebSocket URL: `ws://localhost:8080/ws?matchId=demo&since=<seq>`

## 1. Health
### `GET /api/health` (Public)
Response `200 OK`:
```json
{
  "status": "UP",
  "database": "UP",
  "simulatorRunning": true,
  "activeMatches": 1,
  "aiConfigured": false,
  "timestamp": "2026-12-23T15:00:00Z"
}
```

## 2. Authentication
### `POST /api/auth/signup` (Public)
Always assigns role `FAN`. Rejects weak passwords (<8 chars, missing upper/lower/digit).
Request:
```json
{ "email": "fan@example.com", "password": "Password1", "name": "Aarav" }
```
Response `201 Created`:
```json
{
  "token": "<jwt>",
  "user": { "id": 1, "email": "fan@example.com", "name": "Aarav", "role": "FAN" }
}
```

### `POST /api/auth/login` (Public)
Request:
```json
{ "email": "fan@example.com", "password": "Password1" }
```
Response `200 OK`: `{ "token": "<jwt>", "user": { ... } }`

## 3. Matches & Balls
### `GET /api/matches` (Public)
Returns list of matches with live score summary (`runs`, `wickets`, `overs`, `runRate`, `lastSeq`, `currentOver`, `nextPredictableOver`, teams, status).

### `GET /api/matches/{id}` (Public)
Returns full match detail including live score, active batters/bowler, full batting/bowling scorecard, recent balls, and current over summary.

### `GET /api/matches/{id}/balls?since=0` (Public)
Returns deliveries where `seq > since` in ascending `seq` order, plus current match summary.

### `POST /api/matches/{id}/simulate` (ADMIN only)
Optional body: `{ "count": 1 }` (1..20).
Returns `401` if unauthenticated, `403` if role is `FAN`.
Response `200 OK`: `{ "matchId": "demo", "simulatedCount": 1, "balls": [...], "match": {...} }`

## 4. Predictions & Leaderboard
### `POST /api/matches/{id}/predictions` (Authenticated: FAN/ADMIN)
Request:
```json
{ "overNumber": 5, "bucket": "6-10" }
```
Valid buckets: `0-5`, `6-10`, `11+`.
Errors: `400` invalid bucket, `409` over locked or duplicate prediction.

### `GET /api/matches/{id}/predictions/me` (Authenticated)
Returns current user's predictions for the match.

### `GET /api/matches/{id}/leaderboard` (Public)
Response `200 OK`:
```json
[
  {
    "rank": 1,
    "userId": 1,
    "name": "Aarav",
    "totalPoints": 23,
    "predictionsCount": 3,
    "exactHits": 2,
    "adjacentHits": 1,
    "accuracyPercent": 100.0
  }
]
```

## 5. Fan Chat
### `GET /api/matches/{id}/chat?limit=50` (Public)
Returns recent persisted chat messages in chronological order.

### `POST /api/matches/{id}/chat` (Authenticated: FAN/ADMIN)
Request:
```json
{ "message": "What a cover drive!" }
```
- Rate limit: max `5` messages per user per `10` seconds (`429 Too Many Requests`).
- Abusive content blocked by moderation (`422 Unprocessable Entity`).
- Response `201 Created`: saved message object (also broadcast via WebSocket).

## 6. Ask the Match AI
### `POST /api/matches/{id}/ask` (Public)
Request:
```json
{ "question": "Who is the top scorer?" }
```
Response `200 OK`:
```json
{
  "matchId": "demo",
  "question": "Who is the top scorer?",
  "answer": "Rohan Sharma is the top scorer with 42 runs off 28 balls (5 fours, 2 sixes).",
  "grounded": true,
  "aiPowered": true,
  "sources": ["match_state", "player_stats"],
  "timestamp": "2026-12-23T15:00:00Z"
}
```

## 7. Real-Time WebSocket
Connect to: `ws://<host>/ws?matchId=demo&since=<seq>`

Server emits JSON messages:
- `type: "ball"` — new or replayed delivery with strictly increasing integer `seq`, ball fields, and updated match snapshot.
- `type: "commentary"` — async AI commentary attached to a previously broadcast `seq`.
- `type: "chat"` — newly persisted & moderated fan chat message.
- `type: "leaderboard"` — updated leaderboard triggered after an over is scored.
