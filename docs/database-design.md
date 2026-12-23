# KRIKBUZZ LIVE — Database Design

## Tables & Constraints

### `users`
| Column | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Internal user ID |
| `email` | `VARCHAR(160)` | `NOT NULL UNIQUE` | Lowercased email |
| `name` | `VARCHAR(100)` | `NOT NULL` | Display name |
| `password_hash` | `VARCHAR(255)` | `NOT NULL` | BCrypt hash |
| `role` | `VARCHAR(20)` | `NOT NULL` | `FAN` or `ADMIN` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT NOW()` | Audit |

### `matches`
| Column | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `VARCHAR(50)` | `PRIMARY KEY` | e.g. `demo` |
| `title` | `VARCHAR(160)` | `NOT NULL` | Match title |
| `venue` | `VARCHAR(160)` | `NOT NULL` | Stadium name |
| `format` | `VARCHAR(20)` | `NOT NULL` | `T20` |
| `overs_limit` | `INT` | `NOT NULL` | Default `20` |
| `team_a_name`, `team_a_short`, `team_a_color` | `VARCHAR` | `NOT NULL` | Team A metadata |
| `team_b_name`, `team_b_short`, `team_b_color` | `VARCHAR` | `NOT NULL` | Team B metadata |
| `status` | `VARCHAR(20)` | `NOT NULL` | `LIVE`, `INNINGS_BREAK`, `COMPLETED` |
| `cycle` | `INT` | `NOT NULL DEFAULT 1` | Increments when demo match restarts |
| `innings` | `INT` | `NOT NULL DEFAULT 1` | `1` or `2` |
| `batting_team` | `VARCHAR(10)` | `NOT NULL` | Short code |
| `bowling_team` | `VARCHAR(10)` | `NOT NULL` | Short code |
| `runs` | `INT` | `NOT NULL DEFAULT 0` | Current innings runs |
| `wickets` | `INT` | `NOT NULL DEFAULT 0` | Current innings wickets |
| `legal_balls` | `INT` | `NOT NULL DEFAULT 0` | Counts legal balls only |
| `extras` | `INT` | `NOT NULL DEFAULT 0` | Total extras in innings |
| `wides` | `INT` | `NOT NULL DEFAULT 0` | Wide runs |
| `no_balls` | `INT` | `NOT NULL DEFAULT 0` | No-ball runs |
| `target_runs` | `INT` | `NULL` | Set during innings 2 |
| `first_innings_summary` | `VARCHAR(120)` | `NULL` | e.g. `MMV 168/6 (20.0)` |
| `last_seq` | `INT` | `NOT NULL DEFAULT 0` | Monotonic sequence counter |
| `striker_id`, `non_striker_id`, `bowler_id` | `BIGINT` | `NULL` | Active player IDs |
| `result_text` | `VARCHAR(240)` | `NULL` | Match/innings status text |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT NOW()` | Last update |

### `match_players`
Tracks per-match players and their current cycle/innings statistics (`runs_scored`, `balls_faced`, `fours`, `sixes`, `is_out`, `dismissal_text`, `balls_bowled`, `runs_conceded`, `wickets_taken`, `batting_order`, `role`).
- Index on `(match_id, team_short)`.

### `deliveries`
| Column | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Internal ID |
| `match_id` | `VARCHAR(50)` | `NOT NULL REFERENCES matches(id)` | Match |
| `seq` | `INT` | `NOT NULL` | Strictly increasing per match |
| `cycle` | `INT` | `NOT NULL` | Match cycle |
| `innings` | `INT` | `NOT NULL` | `1` or `2` |
| `over_number` | `INT` | `NOT NULL` | 1-indexed over (`1..20`) |
| `ball_in_over` | `INT` | `NOT NULL` | Legal ball position (`1..6`) or current ball slot |
| `over_label` | `VARCHAR(16)` | `NOT NULL` | e.g. `3.4` |
| `batting_team`, `bowling_team` | `VARCHAR(10)` | `NOT NULL` | Team codes |
| `batter_id`, `batter_name` | `BIGINT`, `VARCHAR` | `NOT NULL` | Striker |
| `bowler_id`, `bowler_name` | `BIGINT`, `VARCHAR` | `NOT NULL` | Bowler |
| `runs_off_bat` | `INT` | `NOT NULL` | Runs hit off bat |
| `extra_runs` | `INT` | `NOT NULL` | Wide/no-ball penalty runs |
| `total_runs` | `INT` | `NOT NULL` | `runs_off_bat + extra_runs` |
| `extra_type` | `VARCHAR(16)` | `NULL` | `WIDE`, `NO_BALL`, or `NULL` |
| `is_legal` | `BOOLEAN` | `NOT NULL` | `false` for wides/no-balls |
| `is_wicket` | `BOOLEAN` | `NOT NULL` | Wicket indicator |
| `wicket_type` | `VARCHAR(30)` | `NULL` | `BOWLED`, `CAUGHT`, `LBW`, `RUN_OUT` |
| `dismissed_player` | `VARCHAR(100)` | `NULL` | Batter out |
| `event_label` | `VARCHAR(16)` | `NOT NULL` | `0`, `1`, `2`, `3`, `4`, `6`, `W`, `WD`, `NB` |
| `score_runs` | `INT` | `NOT NULL` | Snapshot runs after delivery |
| `score_wickets` | `INT` | `NOT NULL` | Snapshot wickets after delivery |
| `score_overs` | `VARCHAR(16)` | `NOT NULL` | Snapshot overs after delivery |
| `run_rate` | `DOUBLE PRECISION` | `NOT NULL` | Snapshot run rate |
| `commentary` | `TEXT` | `NULL` | Populated asynchronously |
| `commentary_source` | `VARCHAR(24)` | `NOT NULL DEFAULT 'PENDING'` | `PENDING`, `GROQ`, `TEMPLATE_FALLBACK` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT NOW()` | Event timestamp |

- `UNIQUE (match_id, seq)`
- `INDEX idx_deliveries_match_over (match_id, cycle, innings, over_number)`
- `INDEX idx_deliveries_match_seq (match_id, seq)`

### `predictions`
| Column | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | ID |
| `match_id` | `VARCHAR(50)` | `NOT NULL REFERENCES matches(id)` | Match |
| `user_id` | `BIGINT` | `NOT NULL REFERENCES users(id)` | Fan |
| `cycle` | `INT` | `NOT NULL` | Match cycle |
| `innings` | `INT` | `NOT NULL` | Innings |
| `over_number` | `INT` | `NOT NULL` | Predicted over (1-indexed) |
| `bucket` | `VARCHAR(10)` | `NOT NULL` | `0-5`, `6-10`, `11+` |
| `actual_runs` | `INT` | `NULL` | Populated once over finishes |
| `actual_bucket` | `VARCHAR(10)` | `NULL` | Populated once over finishes |
| `points` | `INT` | `NULL` | `10`, `3`, or `0` |
| `scored` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Once-only scoring flag |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT NOW()` | Submission time |
| `scored_at` | `TIMESTAMPTZ` | `NULL` | Scoring time |

- `UNIQUE (match_id, user_id, cycle, innings, over_number)`
- `INDEX idx_predictions_match_over_scored (match_id, cycle, innings, over_number, scored)`
- `INDEX idx_predictions_leaderboard (match_id, user_id, scored)`

### `over_scoring_log`
Guarantees idempotent once-only over scoring:
- `UNIQUE (match_id, cycle, innings, over_number)`

### `chat_messages`
| Column | Type | Constraints | Notes |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | ID |
| `match_id` | `VARCHAR(50)` | `NOT NULL REFERENCES matches(id)` | Match |
| `user_id` | `BIGINT` | `NOT NULL REFERENCES users(id)` | Sender |
| `user_name` | `VARCHAR(100)` | `NOT NULL` | Snapshot sender name |
| `user_role` | `VARCHAR(20)` | `NOT NULL` | Snapshot sender role |
| `message` | `VARCHAR(500)` | `NOT NULL` | Moderated text |
| `moderation_source` | `VARCHAR(32)` | `NOT NULL` | `GROQ` or `LOCAL_FALLBACK` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL DEFAULT NOW()` | Time |

- `INDEX idx_chat_match_created (match_id, created_at DESC)`
