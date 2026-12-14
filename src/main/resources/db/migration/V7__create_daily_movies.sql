-- Jeu « Le film du jour » : liste de candidats rafraîchie chaque semaine depuis TMDB /discover/movie,
-- et un film tiré par date (le même pour tous les joueurs).
CREATE TABLE daily_candidate (
    tmdb_id       BIGINT       PRIMARY KEY,
    category      VARCHAR(10)  NOT NULL
        CONSTRAINT daily_candidate_category_check CHECK (category IN ('CLASSIC', 'FRENCH', 'RECENT')),
    refreshed_at  TIMESTAMPTZ  NOT NULL
);

CREATE INDEX daily_candidate_category_idx ON daily_candidate (category);

-- Une ligne par jour de jeu : l'unicité de la date garantit que tout le monde a le même film,
-- même si deux requêtes tirent le film du jour en même temps (la seconde relit la ligne de la première).
CREATE TABLE daily_movie (
    game_date   DATE         PRIMARY KEY,
    tmdb_id     BIGINT       NOT NULL,
    source      VARCHAR(5)   NOT NULL
        CONSTRAINT daily_movie_source_check CHECK (source IN ('AUTO', 'ADMIN')),
    created_at  TIMESTAMPTZ  NOT NULL,
    created_by  UUID         REFERENCES users (id) ON DELETE SET NULL
);

-- Exclusion des films joués dans l'année
CREATE INDEX daily_movie_tmdb_id_idx ON daily_movie (tmdb_id);
