-- Parties des joueurs connectés : font foi, reprises d'un appareil à l'autre. Les essais sont stockés déjà
-- comparés (critères compris), du plus ancien au plus récent : relire une partie ne rappelle pas TMDB.
CREATE TABLE daily_game (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    game_date    DATE         NOT NULL,
    guesses      JSONB        NOT NULL DEFAULT '[]',
    attempts     INTEGER      NOT NULL DEFAULT 0,
    status       VARCHAR(11)  NOT NULL
        CONSTRAINT daily_game_status_check CHECK (status IN ('IN_PROGRESS', 'WON', 'GAVE_UP')),
    score        INTEGER,
    -- Partie commencée après son jour (archives) : ne compte ni dans la série ni dans les statistiques
    archive      BOOLEAN      NOT NULL,
    started_at   TIMESTAMPTZ  NOT NULL,
    finished_at  TIMESTAMPTZ,
    CONSTRAINT daily_game_user_date_key UNIQUE (user_id, game_date)
);

CREATE INDEX daily_game_user_date_idx ON daily_game (user_id, game_date DESC);
