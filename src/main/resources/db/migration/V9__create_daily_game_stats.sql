-- Statistiques globales du film du jour, alimentées par le consommateur de daily-game.events.
-- Une table en base plutôt qu'un state store Kafka Streams : elle survit aux redéploiements.
CREATE TABLE daily_game_stats (
    game_date          DATE        PRIMARY KEY,
    played             INTEGER     NOT NULL DEFAULT 0,
    won                INTEGER     NOT NULL DEFAULT 0,
    total_guesses      BIGINT      NOT NULL DEFAULT 0,   -- essais des parties gagnées (moyenne des gagnants)
    guess_distribution JSONB       NOT NULL DEFAULT '{}', -- victoires par nombre d'essais : {"3": 12, ...}
    updated_at         TIMESTAMPTZ NOT NULL
);

-- Idempotence du consommateur : un événement relivré (au moins une fois) n'est compté qu'une fois.
CREATE TABLE daily_game_stats_event (
    event_id    UUID        PRIMARY KEY,
    game_date   DATE        NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL
);
