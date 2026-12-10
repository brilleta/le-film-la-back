-- « Ma liste » : titres à voir ou vus par chaque utilisateur, avec note et review optionnelles.
-- Titre, affiche et date sont recopiés depuis TMDB à chaque écriture : la liste s'affiche sans rappeler TMDB.
CREATE TABLE user_titles (
    id            UUID         PRIMARY KEY,
    user_id       UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    media_type    VARCHAR(5)   NOT NULL
        CONSTRAINT user_titles_media_type_check CHECK (media_type IN ('MOVIE', 'TV')),
    tmdb_id       BIGINT       NOT NULL,
    status        VARCHAR(15)  NOT NULL
        CONSTRAINT user_titles_status_check CHECK (status IN ('WANT_TO_WATCH', 'WATCHED')),
    -- Note en demi-étoiles : 1 = 0,5 étoile … 10 = 5 étoiles. Note et review réservées aux titres vus.
    rating        INTEGER
        CONSTRAINT user_titles_rating_check CHECK (rating BETWEEN 1 AND 10),
    review        VARCHAR(2000),
    CONSTRAINT user_titles_watched_only_check CHECK (status = 'WATCHED' OR (rating IS NULL AND review IS NULL)),
    title         VARCHAR(500) NOT NULL,
    poster_path   VARCHAR(200),
    release_date  VARCHAR(10),
    watched_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT user_titles_user_title_key UNIQUE (user_id, media_type, tmdb_id)
);

CREATE INDEX user_titles_user_updated_idx ON user_titles (user_id, updated_at DESC);
-- Pour les avis de la communauté sur une fiche (étape suivante).
CREATE INDEX user_titles_title_idx ON user_titles (media_type, tmdb_id);
