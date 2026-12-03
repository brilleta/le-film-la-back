# Mais Si ! Le film là ! (back)

> Décris-le mal, on le trouve quand même.

API Spring Boot de l'application de recherche de films et de séries. Le front React est dans un repo séparé (`le-film-la`) et appelle ce back via `/api`.

## Fonctionnalités

- Recherche classique et tendances via TMDB
- Recherche IA : une description approximative, Claude propose des candidats, chacun est vérifié sur TMDB avant d'être renvoyé
- Comptes utilisateurs (JWT en cookie httpOnly, CSRF en mode SPA), accès à la recherche IA accordé par un administrateur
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

Les événements passent par un **outbox transactionnel** : écrits dans la table `outbox_events` dans la même transaction que la donnée métier, puis relayés vers Kafka juste après le commit et par un balayage périodique. Un broker indisponible ne fait perdre aucun événement, il retarde seulement leur publication. Livraison au moins une fois : les consommateurs dédoublonnent sur l'`event-id` porté en header.

Côté consommation, le back lui-même écoute `ai-access.events` et construit l'**historique des accès IA** (`ai_access_history`), exposé aux admins. L'insertion est idempotente (`INSERT … ON CONFLICT DO NOTHING` sur l'identifiant d'événement), les erreurs transitoires sont réessayées, et un message illisible part en Dead Letter Topic sans bloquer la partition.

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

**En prod**, les trois signaux partent vers Grafana Cloud (offre gratuite) : variables `MANAGEMENT_*` et `OTLP_AUTHORIZATION` dans Render (voir `render.yaml`), le header d'authentification est ajouté par `application-prod.properties`. Le dashboard s'importe tel quel dans Grafana Cloud (*Dashboards* → *New* → *Import*) : les sources de métriques et de logs se choisissent dans les listes en haut. Le back envoie environ 1 200 séries de métriques, pour une limite de 10 000 sur l'offre gratuite.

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
- `POST /api/auth/register|login|logout`, `GET /api/auth/me`
- `POST /api/ai/access-request`
- `GET /api/admin/users`, `POST /api/admin/users/{id}/ai-access/grant|reject|revoke`, `GET /api/admin/users/{id}/ai-access/history` (rôle ADMIN)

## Déploiement

Render (web service Docker, plan gratuit, région Frankfurt), PostgreSQL Neon et Kafka Aiven (plan free). Le blueprint est dans `render.yaml` ; les secrets sont saisis dans le dashboard Render, jamais versionnés. Le service s'endort après 15 minutes sans trafic : grâce à l'outbox, les événements produits juste avant la mise en veille sont publiés au réveil.

### Kafka sur Aiven

1. Créer un service Apache Kafka (plan free) dans le projet Aiven.
2. Activer SASL : Service settings → Advanced configuration → `kafka_authentication_methods.sasl` = true. Le « Service URI » affiche alors un hôte:port SASL.
3. Récupérer l'utilisateur et le mot de passe (onglet Users) et le certificat CA du projet (Overview → « CA certificate »).
4. Renseigner dans Render : `SPRING_PROFILES_ACTIVE=prod,aiven`, `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_USERNAME`, `KAFKA_PASSWORD`, `KAFKA_CA_CERT` (contenu PEM complet) et `KAFKA_TOPIC_REPLICATION_FACTOR` (nombre de brokers du plan, 1 sur le free).

Le profil `aiven` (`application-aiven.properties`) bascule le client en `SASL_SSL` + `SCRAM-SHA-256` et fait confiance au CA Aiven via un SSL bundle Spring Boot. Les topics sont créés au premier démarrage.

---

This product uses the TMDB API but is not endorsed or certified by TMDB.
