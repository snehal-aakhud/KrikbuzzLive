CREATE TABLE IF NOT EXISTS users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(160) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS matches (
    id VARCHAR(50) PRIMARY KEY,
    title VARCHAR(160) NOT NULL,
    venue VARCHAR(160) NOT NULL,
    format VARCHAR(20) NOT NULL,
    overs_limit INT NOT NULL,
    team_a_name VARCHAR(80) NOT NULL,
    team_a_short VARCHAR(10) NOT NULL,
    team_a_color VARCHAR(20) NOT NULL,
    team_b_name VARCHAR(80) NOT NULL,
    team_b_short VARCHAR(10) NOT NULL,
    team_b_color VARCHAR(20) NOT NULL,
    status VARCHAR(24) NOT NULL,
    cycle INT NOT NULL DEFAULT 1,
    innings INT NOT NULL DEFAULT 1,
    batting_team VARCHAR(10) NOT NULL,
    bowling_team VARCHAR(10) NOT NULL,
    runs INT NOT NULL DEFAULT 0,
    wickets INT NOT NULL DEFAULT 0,
    legal_balls INT NOT NULL DEFAULT 0,
    extras INT NOT NULL DEFAULT 0,
    wides INT NOT NULL DEFAULT 0,
    no_balls INT NOT NULL DEFAULT 0,
    target_runs INT,
    first_innings_summary VARCHAR(120),
    last_seq INT NOT NULL DEFAULT 0,
    striker_id BIGINT,
    non_striker_id BIGINT,
    bowler_id BIGINT,
    next_batter_index INT NOT NULL DEFAULT 3,
    partnership_runs INT NOT NULL DEFAULT 0,
    partnership_balls INT NOT NULL DEFAULT 0,
    result_text VARCHAR(240),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS match_players (
    id BIGSERIAL PRIMARY KEY,
    match_id VARCHAR(50) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    team_short VARCHAR(10) NOT NULL,
    name VARCHAR(100) NOT NULL,
    player_role VARCHAR(30) NOT NULL,
    batting_order INT NOT NULL,
    runs_scored INT NOT NULL DEFAULT 0,
    balls_faced INT NOT NULL DEFAULT 0,
    fours INT NOT NULL DEFAULT 0,
    sixes INT NOT NULL DEFAULT 0,
    is_out BOOLEAN NOT NULL DEFAULT FALSE,
    dismissal_text VARCHAR(160),
    balls_bowled INT NOT NULL DEFAULT 0,
    runs_conceded INT NOT NULL DEFAULT 0,
    wickets_taken INT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_match_players_match_team
    ON match_players (match_id, team_short, batting_order);

CREATE TABLE IF NOT EXISTS deliveries (
    id BIGSERIAL PRIMARY KEY,
    match_id VARCHAR(50) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    seq INT NOT NULL,
    cycle INT NOT NULL,
    innings INT NOT NULL,
    over_number INT NOT NULL,
    ball_in_over INT NOT NULL,
    over_label VARCHAR(16) NOT NULL,
    batting_team VARCHAR(10) NOT NULL,
    bowling_team VARCHAR(10) NOT NULL,
    batter_id BIGINT NOT NULL,
    batter_name VARCHAR(100) NOT NULL,
    bowler_id BIGINT NOT NULL,
    bowler_name VARCHAR(100) NOT NULL,
    runs_off_bat INT NOT NULL,
    extra_runs INT NOT NULL,
    total_runs INT NOT NULL,
    extra_type VARCHAR(16),
    is_legal BOOLEAN NOT NULL,
    is_wicket BOOLEAN NOT NULL,
    wicket_type VARCHAR(30),
    dismissed_player VARCHAR(100),
    event_label VARCHAR(16) NOT NULL,
    score_runs INT NOT NULL,
    score_wickets INT NOT NULL,
    score_overs VARCHAR(16) NOT NULL,
    run_rate DOUBLE PRECISION NOT NULL,
    commentary TEXT,
    commentary_source VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_deliveries_match_seq UNIQUE (match_id, seq)
);

CREATE INDEX IF NOT EXISTS idx_deliveries_match_over
    ON deliveries (match_id, cycle, innings, over_number);

CREATE INDEX IF NOT EXISTS idx_deliveries_match_seq
    ON deliveries (match_id, seq);

CREATE TABLE IF NOT EXISTS predictions (
    id BIGSERIAL PRIMARY KEY,
    match_id VARCHAR(50) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    cycle INT NOT NULL,
    innings INT NOT NULL,
    over_number INT NOT NULL,
    bucket VARCHAR(10) NOT NULL,
    actual_runs INT,
    actual_bucket VARCHAR(10),
    points INT,
    scored BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    scored_at TIMESTAMPTZ,
    CONSTRAINT uq_predictions_user_over UNIQUE (match_id, user_id, cycle, innings, over_number)
);

CREATE INDEX IF NOT EXISTS idx_predictions_scoring
    ON predictions (match_id, cycle, innings, over_number, scored);

CREATE INDEX IF NOT EXISTS idx_predictions_leaderboard
    ON predictions (match_id, user_id, scored);

CREATE TABLE IF NOT EXISTS over_scoring_log (
    id BIGSERIAL PRIMARY KEY,
    match_id VARCHAR(50) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    cycle INT NOT NULL,
    innings INT NOT NULL,
    over_number INT NOT NULL,
    actual_runs INT NOT NULL,
    actual_bucket VARCHAR(10) NOT NULL,
    scored_predictions INT NOT NULL DEFAULT 0,
    scored_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_over_scoring_log UNIQUE (match_id, cycle, innings, over_number)
);

CREATE TABLE IF NOT EXISTS chat_messages (
    id BIGSERIAL PRIMARY KEY,
    match_id VARCHAR(50) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_name VARCHAR(100) NOT NULL,
    user_role VARCHAR(20) NOT NULL,
    message VARCHAR(500) NOT NULL,
    moderation_source VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_chat_match_created
    ON chat_messages (match_id, created_at DESC);
