# le-film-la (back)

API de l'appli de recherche de films et séries "le-film-la".
Le front React est dans un repo séparé et appelle ce back via `/api` (proxy nginx en prod).
Déploiement : VPS Hetzner (Arm, 4 Go) + Dokploy, `docker-compose.prod.yml` (front construit depuis son dépôt GitHub, back, Postgres et Kafka KRaft avec volumes nommés, limites mémoire), profil `prod` (Kafka en PLAINTEXT dans le réseau du compose). Seul le front a un domaine ; variables dans l'onglet Environment de Dokploy (écrites dans un `.env`, passées au back par `env_file`) ; push sur `main` = redéploiement (webhooks des deux dépôts). Sauvegarde : service `backup` (`backup/`, pg_dump nocturne vers S3 via rclone, rétention 30 jours, `restore.sh`), variables `S3_*` et `BACKUP_*` dans Dokploy. Voir le README.

## Stack
- Java 21, Spring Boot, Maven (wrapper)
- Spring AI (starter Anthropic), modèle Claude Haiku configurable
- Caffeine (cache), Bucket4j (rate limiting), Actuator (`/actuator/health` uniquement)
- Observabilité : `spring-boot-starter-opentelemetry` (Micrometer Observation + pont OTel). Spans : requêtes HTTP entrantes, appels TMDB (`RestClient.Builder` de Boot, module `spring-boot-starter-restclient`), appels Claude (observations Spring AI, sans le contenu des prompts). `ObservabilityConfig` écarte `/actuator/**`, le flux SSE des stats, les `@Scheduled` et les observations de Spring Security. Export OTLP **seulement si** `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT` est défini (compose : conteneur `lgtm`, Grafana sur `http://localhost:3000`) ; échantillonnage `TRACING_SAMPLING_PROBABILITY` (défaut 1.0). traceId/spanId dans chaque ligne de log. Traces à travers Kafka : `spring.kafka.template/listener.observation-enabled` (header `traceparent`) ; l'outbox stocke le `traceparent` de la requête (colonne `outbox_events.traceparent`, V5) et `OutboxPublisher` le restaure dans un span `outbox publish` (`observability/TraceParents`) ; `SearchEventPublisher` capture le contexte (`ContextSnapshotFactory`) avant de passer la main à son thread ; Kafka Streams n'est pas tracé. Logs : appender `OpenTelemetryAppender` (`logback-spring.xml`, installé par `ObservabilityConfig`), export OTLP vers Loki seulement si `MANAGEMENT_OPENTELEMETRY_LOGGING_EXPORT_OTLP_ENDPOINT` est défini. Métriques OTLP coupées par défaut (`MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true` + `MANAGEMENT_OTLP_METRICS_EXPORT_URL` pour les activer), histogrammes exponentiels ; métriques maison : `outbox.events.pending`, `outbox.events.oldest.pending.age` (`ObservabilityConfig`), `outbox.events.sent{outcome}` (`OutboxPublisher`), `search.events.dropped{reason}` (`SearchEventPublisher`) ; lag et tokens Claude fournis par Spring Kafka et Spring AI. `observability/TraceIdResponseFilter` (après le filtre d'observation HTTP, avant Spring Security) pose le header `X-Trace-Id` sur les réponses dont la trace est échantillonnée. Prod : Grafana Cloud, header `Authorization` des trois exports = `OTLP_AUTHORIZATION` (`application-prod.properties`). Dashboard versionné `observability/grafana/dashboards/le-film-la-back.json` (sources en variables `${prometheus}`/`${loki}`, importable dans Grafana Cloud), monté dans `lgtm` par compose (en PromQL, histogrammes natifs : `histogram_quantile(0.95, rate(x_milliseconds[…]))`, `histogram_count(...)`). Tests : `@AutoConfigureTracing` + `support/InMemorySpans` (voir `TracingIntegrationTest`, `KafkaTracingIntegrationTest`)
- PostgreSQL, Spring Data JPA, Flyway (`ddl-auto=validate` : le schéma ne change que par migration `db/migration/V*__*.sql`)
- Spring Security 7 : BCrypt, JWT HS256 (`spring-security-oauth2-jose`) dans un cookie httpOnly, CSRF en mode SPA
- Kafka (`spring-boot-starter-kafka`) : KRaft local via docker compose (`localhost:9094` depuis l'hôte, `kafka:9092` dans le réseau compose), Kafka UI sur `http://localhost:8090` ; topics déclarés dans `config/KafkaTopics` et créés au démarrage ; un broker absent n'empêche pas le démarrage (`fail-fast=false`)
- Tests : Testcontainers PostgreSQL + Kafka (`TestcontainersConfiguration` à importer dans tout `@SpringBootTest`) ; Docker requis pour `./mvnw verify`

## Commandes
- `./mvnw spring-boot:run` / `./mvnw test` / `./mvnw verify`
- `docker compose up --build` pour lancer en local (`docker compose up -d postgres kafka kafka-ui lgtm` pour ne lancer que l'infra et le back via `spring-boot:run` ; ajouter alors `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT=http://localhost:4318/v1/traces` dans l'environnement pour voir les traces)

## Variables d'environnement
- `ANTHROPIC_API_KEY`, `TMDB_TOKEN`, `ANTHROPIC_MODEL` (optionnel)
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
- `JWT_SECRET` (base64, 32 octets min., sinon refus de démarrer), `JWT_TTL` (optionnel, défaut `PT24H`), `AUTH_COOKIE_SECURE` (optionnel, défaut `true` ; `false` seulement en dev HTTP)
- `KAFKA_BOOTSTRAP_SERVERS` (défaut `localhost:9094`), `KAFKA_TOPIC_PARTITIONS` (défaut 3), `KAFKA_TOPIC_REPLICATION_FACTOR` (défaut 1 ; = nombre de brokers)
- Profil `prod` (`SPRING_PROFILES_ACTIVE=prod`, fixé par `docker-compose.prod.yml`) : header Grafana Cloud (`OTLP_AUTHORIZATION`)
- `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT` (optionnel, URL OTLP/HTTP des traces, `…/v1/traces`), `MANAGEMENT_OPENTELEMETRY_LOGGING_EXPORT_OTLP_ENDPOINT` (`…/v1/logs`), `MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED` + `MANAGEMENT_OTLP_METRICS_EXPORT_URL` (`…/v1/metrics`), `OTLP_AUTHORIZATION` (prod : `Basic <base64(instanceId:token)>` de Grafana Cloud), `TRACING_SAMPLING_PROBABILITY` (optionnel, défaut 1.0) ; à passer en vraies variables d'environnement, pas dans `.env`
- `ADMIN_EMAIL` (optionnel) : au démarrage, ce compte passe ADMIN + accès IA, **seulement si aucun ADMIN n'existe encore** (pas de promotion à l'inscription : les emails ne sont pas vérifiés)
- Les tests importent aussi `.env` : toute valeur qui influe sur un test doit être fixée dans `src/test/resources/config/application.properties`
- Jamais en dur, jamais dans les logs
- `.env.example` à tenir à jour, `.env` non versionné

## Structure
<!-- À ajuster selon l'arborescence réelle -->
- `controller/` : endpoints REST, validation des entrées
- `service/` : logique métier (recherche IA, vérification TMDB)
- `client/` : appels TMDB et Claude
- `entity/`, `repository/` : entités JPA et repositories Spring Data
- `security/` : filtre JWT cookie, filtre CSRF, cookies d'auth, réponses 401/403
- `dto/` : records Java
- `config/` : cache, rate limiting, Spring AI, sécurité (`SecurityConfig`), JWT, topics Kafka (`KafkaTopics`), planification (`SchedulingConfig`, bean `Clock`)
- `events/` : événements métier (`AiAccessEvent`, `AiAccessEventPublisher`), listener `AiAccessEventsListener` (groupe `le-film-la-back.ai-access-history`) ; `events/history/` : table `ai_access_history` alimentée par le listener, insertion idempotente `INSERT … ON CONFLICT (event_id) DO NOTHING` ; `config/KafkaConsumerConfig` : `DefaultErrorHandler`, 2 nouvelles tentatives à 1 s puis DLT `<topic>.DLT` (cause en headers `kafka_dlt-*`), `InvalidEventException` non réessayée ; `events/outbox/` : outbox transactionnel (`Outbox.append` exige une transaction, `OutboxRelay` publie après commit et toutes les `outbox.poll-interval`, `OutboxPublisher` envoie séquentiellement et s'arrête au premier échec pour garder l'ordre)
- `events/titles/` : `UserTitleEvent`, `UserTitleEventPublisher` (« Ma liste », via l'outbox)
- `events/search/` : `SearchTracker` (appelé par les controllers, hors du proxy `@Cacheable` : latence, hit de cache via les mêmes clés que les services, résultats, succès/erreur) publie un `SearchEvent` anonyme (requête normalisée tronquée à 100 caractères, 5 titres max) sur `search.events`, clé = mode `CLASSIC`/`AI` ; `SearchEventPublisher` : fire and forget sans outbox (mesures, pas des faits métier), thread dédié + file bornée (`search-events.queue-capacity`) : la recherche n'attend jamais Kafka
- `stats/` : Kafka Streams (`@EnableKafkaStreams`, application id `le-film-la-back.search-stats`) ; `SearchStatsTopology` agrège `search.events` par mode (`groupByKey`, pas de repartition) en fenêtres d'une minute (grâce 10 s) dans le store `search-stats` **en mémoire et sans changelog** (aucun topic interne, pas de RocksDB : image alpine) → stats remises à zéro à chaque redémarrage, rétention 1 h ; `SearchStatsService` recompose les N dernières minutes par interactive query (`SearchStatsStore`, une seule instance) ; flux pas prêt → 503 `STATS_UNAVAILABLE` ; `SearchStatsBroadcaster` : SSE, un snapshot par tick (`stats.stream.interval`, 2 s, qui sert aussi de heartbeat) et par profondeur demandée quel que soit le nombre d'abonnés, timeout `stats.stream.timeout` (15 min) puis reconnexion par `EventSource`, flux fermés au `@PreDestroy` ; `SecurityConfig` laisse passer le dispatch `ASYNC` (fin de flux, requête déjà autorisée) ; tests de topologie avec `TopologyTestDriver` ; en test, `state-dir` unique par contexte
- `daily/` : jeu « Le film du jour ». `DailyCalendar` (seule source de « aujourd'hui » : minuit-minuit `daily.zone` Europe/Paris, numéro = jours depuis `daily.first-game-date` + 1) ; candidats (`daily_candidate`, V7, rafraîchis par `DailyCandidateRefresher` : catégories CLASSIC/FRENCH/RECENT via TMDB discover) et tirage pondéré (`DailyMovieService`, table `daily_movie` = une ligne par date, `INSERT … ON CONFLICT` : même film pour tous même en tirages concurrents ; pas de répétition sur `daily.no-repeat-days` ; `MovieEligibility` écarte adulte, genres exclus, sans affiche/casting/réalisateur) ; `DailyJobs` (si `daily.jobs-enabled`, désactivé en test) : rafraîchit le lundi et tire les `daily.days-ahead` jours suivants chaque nuit ; `MovieComparator` (13 critères, seuils `daily.compare.*`) ; jokers (`Joker` : palier, coût, joker requis ; `JokerHints` calcule leur état et leur contenu depuis le film du jour en cache TMDB, `credits,keywords` ; `TaglineHint` masque titre, acteurs, personnages, réalisateurs ; `HintImages` réduit (affiche 6 ou 16 px, visage 10 ou 120 px) ou recadre (centre de l'image de fond w780) en PNG, cache `DAILY_POSTERS` ; base des URL `daily.hints.image-base`) ; parties connectées `daily_game` (V8, essais comparés en JSONB ; V10 : `jokers` JSONB `[{ joker, cost }]`, coût payé au moment de le prendre, 0 pour les indices déjà débloqués gratuitement par une partie en cours au passage aux jokers ; `DailyGameStore` sous verrou de ligne, drapeau `archive` = commencée après son jour) ; stats perso (`PlayerStatsService`), archives (`PlayerArchiveService`), stats globales (`DailyGlobalStatsService`, tables `daily_game_stats` + `daily_game_stats_event` pour l'idempotence, V9), admin (`DailyAdminService`)
- `events/daily/` : `DailyGameFinishedEvent` (date, trouvé, essais, score, connecté ; ni joueur ni film) déposé dans l'outbox par `DailyGameEventPublisher` à chaque fin de partie du jour, anonyme comprise → topic `daily-game.events`, clé = date ; rien pour une archive ni un rattachement (partie anonyme déjà comptée à sa fin) ; `DailyGameEventsListener` (groupe `le-film-la-back.daily-game-stats`, DLT) alimente les stats globales par upsert
- `exception/` : @ControllerAdvice et exceptions métier

## Contrat d'API (ne pas le casser : le front en dépend)
- `GET /api/movies/search?q=` : TMDB `/search/multi`, `language=fr-FR`, films, séries **et personnes** (`media_type: "person"`, `known_for`, `known_for_department`, `profile_path`) ; les personnes ne comptent pas dans les titres des stats (`SearchTracker`)
- `GET /api/movies/{type}/{id}` : détail (`movie` ou `tv`) avec credits, videos et `recommendations` (TMDB tel quel : `{ page, results: [titres avec media_type], … }`) ; `watch/providers` de TMDB remplacé par `watch_providers` = offres France (`link`, `flatrate`, `rent`, `buy` : `[{ provider_id, provider_name, logo_path, display_priority }]`, données JustWatch) ou `null`
- `GET /api/movies/{type}/{id}/community` (public, `CommunityService`) → `{ "watchedCount", "ratingCount", "averageRating" (0,5-5 arrondie au dixième, null sans note), "reviewCount", "reviews": [{ "id", "author", "rating", "review", "updatedAt", "mine" }] }` ; `reviews` absent/null pour un visiteur non connecté ; 50 reviews max, les plus récentes d'abord ; une note sans review compte dans la moyenne
- `GET /api/trending` : tendances de la semaine, sans les personnes
- `GET /api/people/{id}` : personne TMDB (`/person/{id}`) avec `combined_credits` (`cast` et `crew`, films et séries, champ `media_type`) ; biographie vide en français → version `en-US` et champ ajouté `biography_language: "en"` (`PersonService`) ; 404 `NOT_FOUND`
- `POST /api/ai/search` `{ "description" }` → `{ "results": [{ "tmdbId", "type", "title", "year", "posterPath", "voteAverage", "reason" }] }`
  - connecté (401 `UNAUTHENTICATED`) avec accès IA `GRANTED` (403 `AI_ACCESS_REQUIRED`), header CSRF obligatoire
- Erreurs : `{ "error", "message" }`
- Toute réponse peut porter le header `X-Trace-Id` (32 caractères hexa) : identifiant de la trace, à afficher avec une erreur pour la retrouver dans Grafana
- Toute modification du contrat doit m'être signalée explicitement

### Auth
- Objet utilisateur (`User`) : `{ "id", "email", "username", "role": "USER"|"ADMIN", "aiAccess": "NONE"|"PENDING"|"GRANTED"|"REJECTED" }`
- `POST /api/auth/register` `{ "email", "username", "password" }` → 201 `User` + cookie de session
  - email valide (stocké en minuscules), pseudo 3-30 caractères, mot de passe 8-72 caractères
  - 409 `EMAIL_TAKEN` / `USERNAME_TAKEN` (comparaison insensible à la casse)
- `POST /api/auth/login` `{ "email", "password" }` → 200 `User` + cookie ; 401 `INVALID_CREDENTIALS` (même réponse que l'email existe ou non)
- `POST /api/auth/logout` → 204, cookie supprimé
- `GET /api/auth/me` → `User` ou 401 `UNAUTHENTICATED`
- `DELETE /api/auth/me` `{ "password" }` → 204 + cookie supprimé : efface le compte et, par cascade, « Ma liste » (notes, reviews) et les parties du jeu ; efface aussi `ai_access_history` et les `outbox_events` clés par son id (`AccountDeletionService`, une transaction). 401 sans session, 403 `INVALID_PASSWORD` (pas 401 : la session reste valide), 409 `LAST_ADMIN` (seul admin), 400 mot de passe vide ; CSRF obligatoire. Restent : stats globales du jeu (anonymes), messages Kafka (rétention 7 jours), sauvegardes (30 jours)
- Cookie de session `auth_token` : JWT, httpOnly, Secure (configurable), SameSite=Lax, Path=/
- Login et register limités par IP (`rate-limit.auth.*`, 429 `RATE_LIMITED`)

### Accès à la recherche IA
- Transitions : `NONE`/`REJECTED` → `PENDING` (demande) ; `NONE`/`PENDING`/`REJECTED` → `GRANTED` (grant, idempotent si déjà `GRANTED`) ; `PENDING` → `REJECTED` (reject) ; `GRANTED` → `NONE` (revoke)
- Transition invalide : 409 `INVALID_AI_ACCESS_TRANSITION` avec message explicite
- Seule la dernière décision est conservée sur `users` ; chaque transition dépose un `AiAccessEvent` (REQUESTED/GRANTED/REJECTED/REVOKED, statuts avant/après, admin décideur, `schemaVersion`) dans `outbox_events`, publié sur `ai-access.events` clé par id utilisateur, headers `event-id` et `event-type`. Livraison au moins une fois : les consommateurs dédoublonnent sur `eventId`. Le listener du back alimente `ai_access_history` (cohérence à terme : quelques ms après la réponse HTTP)
- `POST /api/ai/access-request` → 200 `User` (statut `PENDING`) ; 409 si déjà `PENDING` ou `GRANTED`

### Admin (rôle ADMIN, sinon 403 `FORBIDDEN`)
- `GET /api/admin/users?aiAccess=&q=&page=0&size=20` (size ≤ 100) → `{ "content": [AdminUser], "page", "size", "totalElements", "totalPages" }`
  - `AdminUser` : `{ "id", "email", "username", "role", "aiAccess", "createdAt", "aiAccessRequestedAt", "aiAccessDecidedAt", "aiAccessDecidedBy": { "id", "username" } | null }`
  - `q` : recherche dans l'email ou le pseudo, insensible à la casse ; tri : demandes les plus récentes, puis inscriptions
- `POST /api/admin/users/{id}/ai-access/grant` | `reject` | `revoke` → 200 `AdminUser` ; 404 `NOT_FOUND` ; 409 transition invalide ou `CONCURRENT_MODIFICATION`
- `GET /api/admin/users/{id}/ai-access/history` → `[{ "eventId", "type": "REQUESTED"|"GRANTED"|"REJECTED"|"REVOKED", "previousStatus", "newStatus", "decidedBy": { "id", "username" } | null, "occurredAt" }]`, le plus récent d'abord ; 404 `NOT_FOUND`. Alimenté par Kafka : juste après une action, le front doit refetch (quelques ms de retard possibles)
- `DELETE /api/admin/reviews/{id}` (`id` = identifiant d'entrée des avis de la communauté) → 204 : retire la review, garde note et statut ; idempotent si la review a déjà disparu ; 404 `NOT_FOUND` si l'entrée n'existe plus ; événement `UPDATED` avec `moderatedBy` (id de l'admin) + log
- Un admin ne peut ni révoquer ni refuser son propre accès : 403 `SELF_ACCESS_CHANGE`
- `GET /api/admin/stats?minutes=15` (1 à 60, sinon 400) → `{ "generatedAt", "windowMinutes", "modes": { "CLASSIC"|"AI": { "searches", "errors", "errorRate", "cacheHitRate", "avgLatencyMs", "maxLatencyMs", "topQueries": [{ "value", "count" }], "topTitles": [...] } }, "timeline": [{ "start", "classic", "ai" }] }` ; taux entre 0 et 1, une entrée de `timeline` par minute (minute en cours incluse, zéros compris), top 10 ; 503 `STATS_UNAVAILABLE` au démarrage ou pendant un rééquilibrage. Remis à zéro à chaque redémarrage du back
- `GET /api/admin/stats/stream?minutes=15` (`text/event-stream`, à consommer avec `EventSource`, cookie de session envoyé automatiquement) : événement `stats` (même JSON que ci-dessus) immédiatement puis toutes les 2 s ; événement `unavailable` (`{ "error": "STATS_UNAVAILABLE", "message" }`) tant que le flux Kafka Streams n'est pas prêt, le flux continue ; `retry: 5000` dans le premier événement ; header `X-Accel-Buffering: no` (nginx ne met pas en tampon) ; fermé par le serveur après 15 min, le navigateur se reconnecte seul

### Ma liste (connecté, sinon 401 `UNAUTHENTICATED` ; CSRF sur PUT/DELETE)
- Entrée (`UserTitleResponse`) : `{ "type": "movie"|"tv", "tmdbId", "title", "posterPath", "releaseDate", "status": "WANT_TO_WATCH"|"WATCHED", "rating", "review", "addedAt", "updatedAt", "watchedAt" }` ; `rating` de 0,5 à 5 (pas de 0,5) ou null ; titre, affiche et date recopiés de TMDB à chaque écriture
- `GET /api/me/titles?status=` (optionnel) → liste, la plus récemment modifiée d'abord
- `GET /api/me/titles/{type}/{id}` → entrée ; 404 `NOT_FOUND` si le titre n'est pas dans la liste
- `PUT /api/me/titles/{type}/{id}` `{ "status", "rating"?, "review"? }` → 200 entrée (création ou remplacement complet : un champ absent est effacé) ; 400 `INVALID_REQUEST` (statut manquant, note hors demi-étoiles, review > 2000 caractères, note ou review sur un titre pas vu) ; 404 titre TMDB inconnu ; 409 `CONCURRENT_MODIFICATION` (deux ajouts simultanés)
- `DELETE /api/me/titles/{type}/{id}` → 204, idempotent
- Table `user_titles` (V6, note stockée en demi-étoiles 1-10, unicité utilisateur + titre, suppression en cascade avec le compte). Chaque changement effectif dépose un `UserTitleEvent` (`ADDED`/`UPDATED`/`REMOVED`, statuts, note, `reviewed` booléen : jamais le texte de la review ; `moderatedBy` si un admin a supprimé la review) dans l'outbox → topic `user-titles.events`, clé = id utilisateur ; pas encore de consommateur (base des futures recommandations)

### Film du jour (`/api/daily`, public sauf `/me/**` ; CSRF sur les POST)
- **Le film du jour ne fuit jamais** : ni son id, ni son titre, ni l'URL de son affiche avant la fin de la partie (gagnée ou abandonnée). Tests de non-fuite dans `DailyGameApiIntegrationTest`, `DailyPlayerGameIntegrationTest`
- `{date}` : `today` ou `AAAA-MM-JJ` ; anonyme sur une autre date que aujourd'hui → 401 `UNAUTHENTICATED` ; date future ou avant le premier jour → 404 `NOT_FOUND` ; date invalide → 400
- `GET /api/daily/search?q=` (100 caractères max.) → `[{ "tmdbId", "title", "year", "posterPath" }]`, 10 films, les plus populaires d'abord
- `GET /api/daily/{date}?attempts=&jokers=TITLE,TAGLINE` → `{ "number", "date", "hints": Hints, "game": GameState | null }` ; `attempts` et `jokers` : essais faits et jokers pris selon un anonyme (ignorés pour un connecté) ; `game` : partie enregistrée d'un connecté
- `Hints` : `{ "jokers": [{ "joker", "cost", "unlockAt", "requires" | null, "image", "unlocked", "used", "available" }] (les 9, dans l'ordre des paliers), "penalty" (points des jokers pris), "nextUnlockAt" | null, "title" (titre masqué, `_` par lettre), "keywords": [..], "tagline", "characters": [..] }` ; chaque indice texte est null tant que son joker n'est pas pris ; `available` false : le film n'a pas la donnée (pas d'image de fond…)
- Jokers (`Joker`) : dès 3 essais `TITLE` (100), `KEYWORDS` (75, mots-clés TMDB en anglais) ; dès 5 `TAGLINE` (75), `CHARACTERS` (100) ; dès 8 `FACE_BLURRED` (125), `POSTER_BLURRED` (125) ; dès 10 `STILL` (125), `FACE` (100, après `FACE_BLURRED`), `POSTER` (100, après `POSTER_BLURRED`)
- `POST /api/daily/{date}/jokers` `{ "joker", "attempts", "jokers": [déjà pris] }` (les deux derniers : anonyme) → `Hints` ; 403 `HINT_LOCKED` (palier ou joker requis), 409 `JOKER_USED`, `JOKER_UNAVAILABLE`, `GAME_FINISHED` ; connecté : enregistré sous verrou, sans partie commencée → 403
- `GameState` : `{ "status": "IN_PROGRESS"|"WON"|"GAVE_UP", "guesses": [GuessResult] (du plus récent au plus ancien), "attempts", "score", "movie" (seulement partie finie) }`
- `POST /api/daily/{date}/guesses` `{ "tmdbId", "previousGuesses": [ids], "jokers": [jokers pris] (anonyme) }` → `{ "guess": { "movie", "criteria": [{ "key", "status": "CORRECT"|"PARTIAL"|"WRONG"|"UNKNOWN", "direction": "HIGHER"|"LOWER"|null, "value", "items": [{ "label", "common", "image" (photo TMDB des personnes, absente sinon) }] }], "found" }, "attempts", "hints", "status", "score", "movie" }` ; 409 `ALREADY_GUESSED`, `GAME_FINISHED`
- `POST /api/daily/{date}/give-up?attempts=` (`attempts` : anonyme, pour les stats) → `{ "status": "GAVE_UP", "score": 0, "movie" }`
- `GET /api/daily/{date}/hints/images/{joker}?attempts=` (`FACE_BLURRED`, `FACE`, `POSTER_BLURRED`, `POSTER`, `STILL`) → PNG ; 403 `HINT_LOCKED` : connecté sans ce joker pris, anonyme avant le palier ; 400 pour un joker texte
- `POST /api/daily/{date}/import` (connecté, aujourd'hui seulement, sinon 400) `{ "guesses": [ids du plus ancien au plus récent], "gaveUp", "jokers": [..] }` → `GameState` recalculé (jokers gardés seulement si les essais les débloquaient, au prix du moment) ; 409 `GAME_EXISTS`
- `GET /api/daily/{date}/stats` → `{ "date", "played", "won", "winRate", "averageGuesses" (gagnants, null sans gagnant), "distribution": { "3": 12 } }` ; connecté sans partie finie ce jour-là → 403 `GAME_NOT_FINISHED`. Alimenté par Kafka : quelques ms de retard
- `GET /api/daily/me/stats` → `{ "played", "won", "winRate", "currentStreak", "bestStreak", "distribution" }` (archives exclues)
- `GET /api/daily/me/games?from=&to=` → `{ "days": [{ "date", "number", "status" | null, "attempts", "score", "archive" }], "firstGameDate" }`, du plus récent au plus ancien, 30 jours par défaut, 366 max. (400), bornés au premier jour et à aujourd'hui ; aucun film
- Score : `max(100, 1000 - 75 × (essais - 1) - coût des jokers)`, 0 si abandon. Rate limiting `rate-limit.daily-guess.*` (essais, abandon, import, jokers) et `rate-limit.daily-search.*`
- Admin : `GET /api/admin/daily` → `{ "today", "firstGameDate", "upcoming": [AdminDailyDay] (30 jours à partir de demain), "past": [...] (aujourd'hui et les 29 jours précédents, au plus récent d'abord) }`, `AdminDailyDay` = `{ "date", "number", "movie" | null (pas encore tiré), "source": "AUTO"|"ADMIN" | null, "stats" | null }` ; `PUT /api/admin/daily/{date}` `{ "tmdbId" }` impose un film (400 si injouable) ; `DELETE /api/admin/daily/{date}` rend la date au tirage automatique (nouveau tirage immédiat) ; aujourd'hui et avant → 409 `DATE_LOCKED`

### CSRF
- Le back émet un cookie `XSRF-TOKEN` lisible par le JS dès la première requête (n'importe quel GET)
- Le front doit renvoyer sa valeur dans le header `X-XSRF-TOKEN` sur tout POST/PUT/PATCH/DELETE, sinon 403 `CSRF_INVALID`
- Le jeton change après register/login/logout : relire le cookie à chaque requête, ne pas le mettre en cache
- Aucune exception, `POST /api/ai/search` compris

### Règles d'accès
- Publics : `/api/movies/**`, `/api/people/**`, `/api/trending`, `/api/auth/**`, `/api/daily/**` sauf `/api/daily/me/**`, `/actuator/health`
- `/api/admin/**` : rôle ADMIN
- `/api/ai/search` : connecté + accès `GRANTED` (vérifié par `AiAccessInterceptor`, avant le cache et le rate limiting)
- Tout le reste exige le cookie de session : 401 `UNAUTHENTICATED` sinon, y compris sur une route inexistante
- Session stateless ; le filtre JWT relit l'utilisateur en base à chaque requête (rôle, accès IA, compte supprimé) : un retrait est immédiat
- Un cookie invalide ou expiré est ignoré sur les routes publiques
- Pas de CORS (même domaine via nginx)

## Recherche IA
1. Claude renvoie une sortie structurée (record Java) : 5 à 10 candidats (titre, année, type, raison en français)
2. Chaque candidat est vérifié sur TMDB ; les introuvables sont éliminés
3. Garde-fous : description ≤ 300 caractères, max tokens limité, rate limiting par utilisateur (`rate-limit.ai.*`), cache par description normalisée

## Conventions
- Records pour les DTO, injection par constructeur, pas de logique dans les controllers
- Pas de `@Autowired` sur les champs, pas de `Optional` en paramètre
- Toute nouvelle logique de service accompagnée d'un test unitaire (Claude et TMDB mockés)

## Façon de travailler (économiser le contexte)
- Ne lire que les fichiers nécessaires à la tâche ; pas d'exploration globale sans raison
- Ne jamais ouvrir `target/`, `.mvn/` ni les logs complets
- Modifications ciblées, pas de réécriture de fichier entier pour un petit changement
- Pas de refactor ni de fonctionnalité non demandés ; proposer plutôt que faire
- Réponses courtes : résumé des changements, sans recopier le code
- Lancer `./mvnw verify` une fois à la fin d'une étape, pas après chaque micro-modif
- Si une demande est ambiguë, poser une question plutôt que deviner
