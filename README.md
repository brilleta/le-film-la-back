# Mais Si ! Le film là ! (back)

> Décris-le mal, on le trouve quand même.

API Spring Boot de l'application de recherche de films et de séries. Le front React est dans un repo séparé (`le-film-la`) et appelle ce back via `/api`.

## Fonctionnalités

- Recherche classique et tendances via TMDB
- Recherche IA : une description approximative, Claude propose des candidats, chacun est vérifié sur TMDB avant d'être renvoyé
- Comptes utilisateurs (JWT en cookie httpOnly, CSRF en mode SPA), accès à la recherche IA accordé par un administrateur
- Jeu « Le film du jour » : un film mystère par jour (minuit à Paris), essais illimités comparés sur 13 critères, indices par paliers (slogan masqué, affiche floutée côté serveur), parties anonymes ou enregistrées pour les connectés (série, stats, archives), statistiques globales du jour via Kafka, programme modifiable par les admins
- Événements Kafka : les transitions d'accès IA sont publiées sur un topic pour alimenter un historique et des tableaux de bord

## Stack

- Java 21, Spring Boot 4, Maven (wrapper)
- Spring AI (Anthropic), Spring Security, Spring Data JPA, Flyway, Spring Kafka
- PostgreSQL, Apache Kafka (KRaft)
- Caffeine (cache), Bucket4j (rate limiting), Actuator (`/actuator/health`)
- Observabilité : OpenTelemetry (via Micrometer), Grafana LGTM en local
- Tests : JUnit 5, Testcontainers (PostgreSQL et Kafka)

## Démarrer en local

Prérequis : Docker, Java 21 (ou juste Docker pour tout lancer en conteneurs).

1. Copier `.env.example` en `.env` et renseigner au minimum `ANTHROPIC_API_KEY`, `TMDB_TOKEN`, `DB_USERNAME`, `DB_PASSWORD` et `JWT_SECRET` (`openssl rand -base64 32`). En local, mettre `AUTH_COOKIE_SECURE=false`.
2. Lancer l'infrastructure :

   ```sh
   docker compose up -d postgres kafka kafka-ui lgtm
   ```

3. Lancer le back :

   ```sh
   ./mvnw spring-boot:run
   ```

L'API répond sur `http://localhost:8080`, Kafka UI sur `http://localhost:8090`, Grafana sur `http://localhost:3000`.

Pour tout lancer en conteneurs, back compris : `docker compose up --build`.

## Kafka

- Broker KRaft mono-nœud dans `docker-compose.yml`, sans ZooKeeper
- Depuis l'hôte : `localhost:9094` ; depuis le réseau compose : `kafka:9092`
- Les topics sont déclarés dans `config/KafkaTopics` et créés au démarrage
- Un broker absent n'empêche pas le back de démarrer

| Topic | Contenu | Clé |
|---|---|---|
| `ai-access.events` | Transitions d'accès à la recherche IA (demande, grant, reject, revoke) | id utilisateur |
| `ai-access.events.DLT` | Messages que le consommateur n'a pas pu traiter, avec la cause en headers | idem |
| `daily-game.events` | Fins de partie du film du jour (date, trouvé, essais, score ; ni joueur ni film) | date de jeu |
| `daily-game.events.DLT` | Messages invalides du topic précédent | idem |

Les événements passent par un **outbox transactionnel** : écrits dans la table `outbox_events` dans la même transaction que la donnée métier, puis relayés vers Kafka juste après le commit et par un balayage périodique. Un broker indisponible ne fait perdre aucun événement, il retarde seulement leur publication. Livraison au moins une fois : les consommateurs dédoublonnent sur l'`event-id` porté en header.

Côté consommation, le back lui-même écoute `ai-access.events` et construit l'**historique des accès IA** (`ai_access_history`), exposé aux admins, et écoute `daily-game.events` pour tenir les **statistiques globales du jour** (`daily_game_stats`, en base plutôt qu'en state store Kafka Streams pour survivre aux redéploiements). L'insertion est idempotente (`INSERT … ON CONFLICT DO NOTHING` sur l'identifiant d'événement), les erreurs transitoires sont réessayées, et un message illisible part en Dead Letter Topic sans bloquer la partition.

## Observabilité

Chaque requête produit une **trace OpenTelemetry** : le span de la requête HTTP, avec en enfants les appels à TMDB et à Claude (durée, statut, erreur). Le `traceId` est ajouté à chaque ligne de log, ce qui permet de retrouver la trace complète à partir d'une erreur dans les logs.

- Instrumentation par Micrometer Observation (`spring-boot-starter-opentelemetry`), sans agent Java
- Export OTLP/HTTP, activé seulement si `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT` est défini : sans collecteur, rien n'est envoyé
- En local, le conteneur `lgtm` (Grafana, Tempo, Loki, Prometheus) reçoit traces, logs et métriques : Grafana → *Explore* → *Tempo*
- La trace traverse Kafka : le producteur ajoute le header W3C `traceparent`, le consommateur le reprend. Une demande d'accès IA se lit donc d'un bout à l'autre : requête HTTP → `outbox publish` → envoi Kafka → listener qui écrit l'historique
- L'outbox publie plus tard, depuis un autre thread : le `traceparent` de la requête est enregistré avec l'événement (colonne `traceparent`) et restauré au moment de l'envoi. Le trou entre la fin de la requête et la publication se voit dans la trace
- Kafka Streams (stats des recherches) n'est pas instrumenté : il garde les headers mais ne produit pas de span
- Non tracés : les sondes `/actuator`, le flux SSE des stats, les tâches planifiées et les étapes internes de Spring Security
- Le contenu des prompts envoyés à Claude n'est jamais enregistré dans les traces

**Logs** : chaque log part aussi en OTLP vers Loki (appender OpenTelemetry déclaré dans `logback-spring.xml`), avec son `trace_id` en attribut : depuis un log d'erreur dans Grafana, un clic ouvre la trace. Activé seulement si `MANAGEMENT_OPENTELEMETRY_LOGGING_EXPORT_OTLP_ENDPOINT` est défini.

**Métriques** (OTLP, poussées vers Prometheus ; coupées sauf si `MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true` et `MANAGEMENT_OTLP_METRICS_EXPORT_URL` sont définis) :

| Métrique | Ce qu'elle dit |
| --- | --- |
| `outbox.events.pending`, `outbox.events.oldest.pending.age` | Événements pas encore publiés et âge du plus ancien : Kafka ne reçoit plus rien si ça monte |
| `outbox.events.sent{outcome}` | Envois de l'outbox, succès et échecs |
| `search.events.dropped{reason}` | Mesures de recherche perdues (file pleine, envoi en échec) |
| `kafka.consumer.fetch.manager.records.lag` | Retard des consommateurs, par topic et partition (fourni par Spring Kafka) |
| `gen_ai.client.token.usage{gen_ai.token.type}` | Tokens Claude consommés, entrée et sortie (fourni par Spring AI) |
| `http.server.requests`, `http.client.requests` | Débit, erreurs et latence de l'API et de TMDB, en histogrammes exponentiels (une série par histogramme) |

**Dashboard** : `observability/grafana/dashboards/le-film-la-back.json`, versionné et chargé automatiquement par le conteneur `lgtm` (Grafana → *Dashboards* → dossier *le-film-la*). Il regroupe l'outbox et le lag Kafka, l'API, le coût et la latence de Claude, et les logs d'avertissement et d'erreur.

**`X-Trace-Id`** : chaque réponse de l'API (erreurs comprises) porte l'identifiant de sa trace, ce qui permet de retrouver une requête précise dans Tempo à partir d'une capture d'écran ou d'un signalement.

**En prod**, les trois signaux partent vers Grafana Cloud (offre gratuite) : variables `MANAGEMENT_*` et `OTLP_AUTHORIZATION` dans l'onglet Environment de Dokploy, le header d'authentification est ajouté par `application-prod.properties`. Le dashboard s'importe tel quel dans Grafana Cloud (*Dashboards* → *New* → *Import*) : les sources de métriques et de logs se choisissent dans les listes en haut. Le back envoie environ 1 200 séries de métriques, pour une limite de 10 000 sur l'offre gratuite.

`docker compose up --build` active traces, logs et métriques. Pour lancer le back hors de compose :

```sh
docker compose up -d postgres kafka kafka-ui lgtm
MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT=http://localhost:4318/v1/traces \
MANAGEMENT_OPENTELEMETRY_LOGGING_EXPORT_OTLP_ENDPOINT=http://localhost:4318/v1/logs \
MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=true MANAGEMENT_OTLP_METRICS_EXPORT_URL=http://localhost:4318/v1/metrics \
./mvnw spring-boot:run
```

## Tests

```sh
./mvnw test      # tests unitaires et d'intégration
./mvnw verify    # idem, à lancer avant de pousser
```

Docker est requis : les tests qui chargent le contexte Spring démarrent un PostgreSQL et un Kafka jetables via Testcontainers.

## Variables d'environnement

| Variable | Rôle | Défaut |
|---|---|---|
| `ANTHROPIC_API_KEY` | Clé API Anthropic | obligatoire |
| `ANTHROPIC_MODEL` | Modèle Claude | `claude-haiku-5-5` |
| `TMDB_TOKEN` | Jeton TMDB (v4) | obligatoire |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL | obligatoires |
| `JWT_SECRET` | Clé de signature, base64, 32 octets min. | obligatoire |
| `JWT_TTL` | Durée de session (ISO-8601) | `PT24H` |
| `AUTH_COOKIE_SECURE` | Cookie Secure | `true` |
| `ADMIN_EMAIL` | Premier admin, promu au démarrage si aucun admin n'existe | vide |
| `KAFKA_BOOTSTRAP_SERVERS` | Brokers Kafka | `localhost:9094` |
| `KAFKA_TOPIC_PARTITIONS` | Partitions des topics créés | `3` |
| `KAFKA_TOPIC_REPLICATION_FACTOR` | Réplication des topics créés | `1` |

Le fichier `.env` est lu au démarrage et n'est jamais versionné.

## API

Voir le contrat détaillé dans `CLAUDE.md`. En résumé :

- `GET /api/movies/search?q=`, `GET /api/movies/{movie|tv}/{id}`, `GET /api/trending`
- `POST /api/ai/search` (connecté, accès IA accordé)
- `POST /api/auth/register|login|logout`, `GET /api/auth/me`, `DELETE /api/auth/me` (suppression du compte, mot de passe demandé)
- `POST /api/ai/access-request`
- `GET /api/admin/users`, `POST /api/admin/users/{id}/ai-access/grant|reject|revoke`, `GET /api/admin/users/{id}/ai-access/history` (rôle ADMIN)
- Film du jour : `GET /api/daily/search?q=`, `GET /api/daily/{today|date}`, `POST /api/daily/{date}/guesses|give-up|import`, `GET /api/daily/{date}/hints/poster`, `GET /api/daily/{date}/stats`, `GET /api/daily/me/stats|games` ; admin : `GET /api/admin/daily`, `PUT|DELETE /api/admin/daily/{date}`

Le premier jour du jeu est fixé par `daily.first-game-date` (`application.properties`) : le jeu n°1 est ce jour-là. Au premier démarrage, le back remplit la liste des candidats depuis TMDB (quelques dizaines de requêtes) et tire les films des 7 prochains jours.

## Déploiement

Un VPS (Hetzner, Arm, 4 Go) piloté par [Dokploy](https://dokploy.com), qui déploie `docker-compose.prod.yml` : front (construit depuis son dépôt, nginx proxifie `/api`), back, PostgreSQL et Kafka KRaft, avec volumes nommés et limite mémoire par service. Seul le front reçoit un domaine (HTTPS Let's Encrypt via Traefik) ; le back, la base et Kafka ne sont joignables que dans le réseau du compose. Environ 1 Go de RAM pour l'appli complète.

1. Dans Dokploy : service **Compose** (type Docker Compose), provider Git sur ce dépôt, branche `main`, chemin `./docker-compose.prod.yml`.
2. Onglet **Environment** : `DB_USERNAME`, `DB_PASSWORD` (nouveaux, base locale au VPS), `TMDB_TOKEN`, `ANTHROPIC_API_KEY`, `ANTHROPIC_MODEL`, `JWT_SECRET`, `ADMIN_EMAIL`, et les variables Grafana Cloud (`MANAGEMENT_*`, `OTLP_AUTHORIZATION`). Le compose fixe lui-même `SPRING_PROFILES_ACTIVE=prod`, `DB_URL` et `KAFKA_BOOTSTRAP_SERVERS`. Une ligne Grafana sans valeur doit être supprimée, pas laissée vide.
3. Onglet **Domains** : service `front`, port 80, HTTPS Let's Encrypt, puis redéployer (les labels Traefik sont posés au déploiement).
4. Webhook de déploiement (onglet Deployments) ajouté aux deux dépôts GitHub (back et front), événement push : tout push sur `main` redéploie.

### Sauvegardes

Le service `backup` (`backup/`, image `postgres:18-alpine` + rclone) fait un `pg_dump` (format custom, compressé) chaque nuit à 3 h 30, heure de Paris, vérifie qu'il se relit (`pg_restore --list`), l'envoie vers un stockage S3 puis supprime les dumps de plus de 30 jours. Un dump logique plutôt qu'une copie du volume : la copie à chaud des fichiers d'un Postgres en marche peut être incohérente.

Variables (onglet **Environment** de Dokploy) :

| Variable | Rôle | Défaut |
| --- | --- | --- |
| `S3_ENDPOINT` | URL S3 du fournisseur (`https://…`) | obligatoire |
| `S3_REGION` | Région (`auto` convient à la plupart) | `auto` |
| `S3_BUCKET` | Bucket, à créer à l'avance | obligatoire |
| `S3_ACCESS_KEY_ID`, `S3_SECRET_ACCESS_KEY` | Clé limitée à ce bucket (lecture, écriture, suppression) | obligatoires |
| `S3_PREFIX` | Dossier dans le bucket | `le-film-la` |
| `BACKUP_CRON` | Planification (cron à 5 champs) | `30 3 * * *` |
| `BACKUP_RETENTION_DAYS` | Durée de conservation | `30` |
| `BACKUP_PING_URL` | URL de surveillance (healthchecks.io…) appelée après chaque sauvegarde, `…/fail` en cas d'échec | aucune |

Sans les variables S3, le service démarre mais chaque sauvegarde échoue en le disant dans ses logs (et pingue `…/fail`).

Depuis le terminal du service `backup` dans Dokploy (ou `docker compose exec backup …` sur le VPS) :

- `backup.sh` : sauvegarde immédiate
- `restore.sh` : liste les dumps
- `restore.sh latest` ou `restore.sh <fichier>` : **remplace** le contenu de la base par ce dump (une seule transaction : en cas d'erreur, rien n'est changé). Arrêter le service `back` avant, le relancer après.

Pour vérifier une restauration sans toucher à la prod : `PGDATABASE=restore_test restore.sh latest` dans une base créée pour l'occasion (`createdb restore_test`, puis `dropdb restore_test`).

---

This product uses the TMDB API but is not endorsed or certified by TMDB.
