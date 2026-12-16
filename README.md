# 🐢 Tortoise

*Slow and fair wins the race.*

[![CI](https://github.com/Mariam-44/Tortoise/actions/workflows/ci.yml/badge.svg)](https://github.com/Mariam-44/Tortoise/actions/workflows/ci.yml)

A backend for **fair ticket allocation** when demand is far bigger than supply: derby matches,
concerts, limited drops.

"First click wins" rewards bots, brokers and fast connections, and melts servers at on-sale time.
Tortoise replaces the race:

1. **Registration stays open for a window** (say, 24 hours). Arriving early gives no advantage, so there's no stampede.
2. **One entry per account**, enforced by the database, not by an `if`.
3. **A provably fair draw.** The organizer commits to a random seed *before* registration closes and
   reveals it *after* the draw. Anyone can re-run the draw and check their own rank.
4. **Winners confirm within a payment window.** Unconfirmed seats go automatically to the next fan on
   the waitlist, in rank order.

**Stack:** Java 21 · Spring Boot 4 · Spring Security (JWT resource server) · Spring Data JPA / Hibernate ·
PostgreSQL 17 · Flyway · Bucket4j · Testcontainers · JUnit 5 · Docker Compose · GitHub Actions · OpenAPI

---

## How it works

```mermaid
sequenceDiagram
    actor O as Organizer
    actor F as Fans
    participant T as Tortoise
    participant DB as PostgreSQL

    O->>T: POST /events (JWT, role ORGANIZER) → DRAFT, owned by O
    O->>T: POST /events/{id}/publish
    T->>DB: store secret seed + sha256(seed) (public commitment)
    F->>T: POST /events/{id}/entries (JWT, role FAN) during the window
    T->>DB: INSERT, UNIQUE(event_id, fan_id) blocks a second entry
    O->>T: POST /events/{id}/draw (after the window closes)
    T->>DB: SELECT ... FOR UPDATE on the event, rank by sha256(seed:fanId)
    T-->>F: top N = WON (24h to confirm), rest = WAITLISTED, seed revealed
    F->>T: POST /events/{id}/entries/me/confirm
    Note over T,DB: Every 30s: expired WON → EXPIRED, next WAITLISTED → WON
```

### Lifecycles

```
Event:  DRAFT ──publish──► PUBLISHED ──draw──► DRAWN
          └──────cancel───────┴──► CANCELLED

Entry:  REGISTERED ──draw──► WON ──confirm──► CONFIRMED
            │                 └──deadline──► EXPIRED  (seat goes to the waitlist)
            └──draw──► WAITLISTED ──seat frees up──► WON
```

### Why the draw is fair, and checkable

| Step | What happens | Why it matters |
|---|---|---|
| Publish | Tortoise picks 32 random bytes (`SecureRandom`) as `seed` and publishes only `sha256(seed)`. | The seed is fixed before anyone registers. It can't be swapped later without breaking the commitment. |
| Draw | Each fan's score is `sha256(seed + ":" + fanId)`. Lowest score = rank 1. | Rank depends only on the seed and your id. Arrival order, speed and retries don't matter. |
| After | The seed is revealed (`GET /events/{id}/draw`) and each fan sees their own `drawScore`. | Anyone can check `sha256(seed) == commitment` and recompute their score with any SHA-256 tool. |

The trade-offs (such as the organizer knowing the seed early) and the planned fix are in
[ADR 002](docs/decisions/002-commit-reveal-draw.md).

## Concurrency: every race has a guard

| Race | Guard | Proven by |
|---|---|---|
| One fan spams "register" from 50 threads | `UNIQUE (event_id, fan_id)` constraint → `409 ALREADY_REGISTERED` | `ConcurrencyTest` |
| Two "draw" clicks at the same moment | `SELECT ... FOR UPDATE` on the event row; the second sees `DRAWN` → `409` | `ConcurrencyTest` |
| A registration commits while the draw is reading entries | Registration holds `FOR SHARE` on the event; the draw's `FOR UPDATE` waits for it | design, [ADR 003](docs/decisions/003-concurrency-strategy.md) |
| Winner confirms exactly as the deadline passes | Entry row locked; deadline checked *under the lock*; the expiry job takes the same lock | design + `DrawFlowTest` (deadline rules) |
| Two organizers edit the same event | `@Version` optimistic locking → `409 CONCURRENT_UPDATE`, never a lost update | `EventServiceTest` |
| 50 parallel creates of the same event | Partial unique index `(lower(name), lower(venue), day) WHERE status <> 'CANCELLED'` | `EventServiceTest` |

The race tests start 20–50 threads behind a `CountDownLatch` "start gun" and run against a **real
PostgreSQL** (Testcontainers), because locks and constraints are database behaviour that an
in-memory fake can't prove. Removing the draw's `FOR UPDATE` makes the parallel-draw test fail every time.

## Security

### Authentication

- `POST /auth/register` creates an account (always a **FAN**) and returns a token. `POST /auth/login` returns a token.
- Passwords are hashed with **BCrypt** (cost 10). 8–72 characters, because BCrypt reads only 72 bytes.
- Tokens are **HS256-signed JWTs** (Spring Security resource server, Nimbus): `sub` = user id, `role`,
  `iss`, `iat`, `exp`. Lifetime 1 hour. Signature, issuer and expiry are checked on every request.
- Stateless: no sessions or cookies, so no CSRF surface. Send `Authorization: Bearer <token>`.
- Login gives the same answer, in about the same time, for "unknown email" and "wrong password",
  so it can't be used to find out who has an account.
- Errors use the standard format: `401 UNAUTHORIZED` (missing, expired, tampered or foreign token),
  `401 INVALID_CREDENTIALS`, `403 FORBIDDEN`.

### Roles and ownership

| Role | Can |
|---|---|
| **FAN** | Enter draws; see and confirm **their own** entry only (the fan id comes from the token, never the request) |
| **ORGANIZER** | Create events; edit, publish, cancel and draw **only events they own** |
| **ADMIN** | Everything an organizer can, on any event; list users; change roles |

Roles are checked at the URL level (`SecurityConfig`). Ownership needs the event's data, so the
services check it (`EventService.requireCanManage`). Nobody can sign up as an organizer or admin:
an admin promotes accounts, and the first admin comes from environment variables at startup.

### Rate limiting

Token buckets (Bucket4j), refilled gradually. Over the limit: `429 RATE_LIMITED` + `Retry-After`,
and every limited response carries `X-RateLimit-Limit` / `X-RateLimit-Remaining`.

| Endpoint | Limit | Keyed by |
|---|---|---|
| `POST /auth/login`, `POST /auth/register` (shared) | 10 per minute | client IP |
| `POST /events/{id}/entries` | 5 per minute | user (IP if not logged in) |

Buckets live in a bounded in-memory cache (100,000 clients). See Limitations for multi-instance setups.

Two details keep the limits from being dodged:

- **Paths are matched like Spring routes them**, decoded, with the same matcher type as the security rules.
  So `/auth/%6Cogin` (an encoded "l") counts against the login budget, just as `/auth/login` does.
- **The client IP is the TCP peer address.** `X-Forwarded-For` is ignored unless trusted proxies are
  configured (see Deploying), so a client can't send a new fake IP with each request.

## Run it

**From the IDE** (needs JDK 21+ and Docker): start the database, then run `TortoiseApplication`.
With no profile set, the **dev** profile is used: local database, a public dev JWT key, and an
admin `admin@tortoise.local` / `local-admin-pass-123`.

```bash
docker compose up db
```

```bash
./mvnw spring-boot:run
```

Swagger UI: `http://localhost:8080/swagger-ui.html`. [`requests.http`](requests.http) walks through
the whole flow in IntelliJ, saving tokens as it goes.

**Everything in Docker, production profile:**

```bash
cp .env.example .env
```

Fill in `.env` (at least `TORTOISE_JWT_SECRET`, e.g. from `openssl rand -base64 48`), then:

```bash
docker compose up --build
```

## Configuration

Profiles: **dev** (default when none is set: local defaults, Swagger on) and **prod** (set by the
Docker image: no defaults for secrets, Swagger off, safe error responses). Settings come from
environment variables:

| Variable | Required in prod | Default | Meaning |
|---|---|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | yes | dev: local Compose DB | PostgreSQL connection |
| `TORTOISE_JWT_SECRET` | yes | dev: public dev key | HS256 key, 32+ bytes. Startup fails if it's missing, short, or the dev key |
| `TORTOISE_JWT_TTL` | no | `PT1H` | Token lifetime (ISO-8601 duration) |
| `TORTOISE_JWT_ISSUER` | no | `tortoise` | `iss` claim written and required |
| `TORTOISE_ADMIN_EMAIL`, `TORTOISE_ADMIN_PASSWORD` | first deploy | none | Creates the first ADMIN if it doesn't exist (password 12+ chars) |
| `TORTOISE_RATE_LIMIT_AUTH`, `TORTOISE_RATE_LIMIT_ENTRIES` | no | `10`, `5` | Requests per minute |
| `TORTOISE_PAYMENT_WINDOW` | no | `PT24H` | Time winners have to confirm |
| `DB_POOL_SIZE` | no | `10` | Connection pool size (prod) |
| `TORTOISE_FORWARD_HEADERS_STRATEGY` | behind a proxy | `none` | Set to `native` to read `X-Forwarded-*` from trusted proxies |
| `TORTOISE_TRUSTED_PROXIES` | behind a proxy | none | Regex of proxy addresses whose forwarded headers are believed, e.g. `10\.0\.1\.\d{1,3}` |

## Deploying

The image is a plain 12-factor container: one jar, configured only by environment variables, running as
a non-root user with the prod profile.

1. Provision PostgreSQL 17. Flyway creates and upgrades the schema on startup.
2. Set the variables above from your platform's secret store (never in the image or the repo).
3. Run the image behind HTTPS (a load balancer or reverse proxy). By default the app ignores
   `X-Forwarded-*`, so every request would seem to come from the proxy and share one rate-limit budget.
   Set `TORTOISE_FORWARD_HEADERS_STRATEGY=native` and `TORTOISE_TRUSTED_PROXIES` to the proxy's addresses.
   Tomcat then believes the headers only from those addresses, and takes the rightmost
   `X-Forwarded-For` entry that isn't a proxy, so fake addresses a client adds in front are ignored.
   The proxy must append to `X-Forwarded-For` (nginx: `$proxy_add_x_forwarded_for`).
4. Point health checks at `/actuator/health/readiness` (ready for traffic) and `/actuator/health/liveness`.
5. Shutdown is graceful: in-flight requests get up to 20 s to finish.

## Tests

```bash
./mvnw verify
```

89 tests, unit + integration + HTTP (Docker must be running for Testcontainers):

| Suite | Covers |
|---|---|
| `FairDrawTest` | Commitment matches a known SHA-256, ranking is deterministic, input order doesn't matter, rank 1 is uniform over 5,000 draws |
| `DrawFlowTest` | The full story: register, draw, reproduce the draw from public data, confirm, expire, promote the waitlist, never more seats than exist |
| `ConcurrencyTest` | Register spam, 50 fans at once, parallel draws |
| `EventServiceTest` | Duplicate rules, publish commitment, lost-update protection |
| `ApiTest` | Status codes, `Location` header, error format, full flow over HTTP with tokens |
| `AuthTest` | Sign-up, BCrypt storage, login, same error for unknown email and wrong password, tampered, foreign-key and expired tokens |
| `AuthorizationTest` | Every role against every protected action, ownership, admin role changes |
| `RateLimitTest` | 429 after the limit, per-IP and per-user budgets, refill over time, URL-encoded paths share the same budget |
| `ForwardedHeaders*Test` | Real Tomcat, prod profile: rotating `X-Forwarded-For` doesn't help a client; behind a trusted proxy, real client IPs count separately and fake addresses a client adds in front are ignored |
| `ConfigSafetyTest`, `ProdProfileTest` | Missing, short or dev secrets stop startup; prod hides API docs and health details |

CI runs the suite, then builds the image and starts the real Compose stack until it reports ready.

## API

| Method | Path | Who | Success | Errors |
|---|---|---|---|---|
| `POST` | `/auth/register` | anyone | `201` + token | `400`, `409 EMAIL_TAKEN`, `429` |
| `POST` | `/auth/login` | anyone | `200` + token | `400`, `401 INVALID_CREDENTIALS`, `429` |
| `GET` | `/auth/me` | logged in | `200` | `401` |
| `POST` | `/events` | organizer, admin | `201` + `Location` | `400`, `401`, `403`, `409 DUPLICATE_EVENT` |
| `GET` | `/events?from&to&status&page&size` | anyone | `200` | `400` |
| `GET` | `/events/{id}` | anyone | `200` | `404` |
| `PATCH` | `/events/{id}` | owner, admin | `200` | `400`, `401`, `403`, `404`, `409` |
| `POST` | `/events/{id}/publish` | owner, admin | `200` | `400`, `401`, `403`, `404`, `409` |
| `POST` | `/events/{id}/cancel` | owner, admin | `200` | `401`, `403`, `404`, `409` |
| `POST` | `/events/{id}/entries` | fan | `201` | `401`, `403`, `404`, `409 REGISTRATION_CLOSED`, `409 ALREADY_REGISTERED`, `429` |
| `GET` | `/events/{id}/entries/me` | fan | `200` | `401`, `403`, `404` |
| `POST` | `/events/{id}/entries/me/confirm` | fan | `200` | `401`, `403`, `404`, `409 OFFER_EXPIRED` |
| `POST` | `/events/{id}/draw` | owner, admin | `200` | `401`, `403`, `404`, `409` |
| `GET` | `/events/{id}/draw` | anyone | `200` (commitment; seed and counts after the draw) | `404` |
| `GET` | `/admin/users` | admin | `200` | `401`, `403` |
| `PATCH` | `/admin/users/{id}/role` | admin | `200` | `400`, `401`, `403`, `404`, `409` |

There is no `DELETE`: events are cancelled, never erased. Every error uses one format:

```json
{
  "status": 403,
  "error": "FORBIDDEN",
  "message": "You can only manage events you organize",
  "path": "/events/1/publish",
  "timestamp": "2027-01-01T10:00:00Z"
}
```

### Rules

1. Dates are ISO-8601 (`2027-01-10T19:00:00Z`) and stored in UTC.
2. `registrationOpensAt < registrationClosesAt`, and registration closes at least 24 hours before the event.
3. `totalSeats` is between 1 and 200,000.
4. No two active events share a name and venue (case-insensitive) on the same UTC day. Cancelling frees the name.
5. After publishing, only the description can change. After the draw, the event can't be cancelled (refunds aren't supported yet).
6. Winners get 24 hours to confirm, but never past the start of the event.
7. Unknown JSON fields are rejected with `400`, never silently ignored.

## Project layout

```
com.tortoise
├── auth       sign-up, login, /auth/me
├── user       accounts, roles, admin endpoints, first-admin bootstrap
├── security   JWT config, Actor (who is calling), JSON 401/403, production safety check
├── ratelimit  Bucket4j limiter and the filter that applies it
├── event      events: entity, Spring Data repository (+ row locks), service (+ ownership), controller
├── entry      registration and confirmation
├── draw       FairDraw (pure algorithm), draw + waitlist promotion, the expiry job
└── common     errors, paging, clock, settings
src/main/resources/db/migration   Flyway: schema, constraints and indexes, versioned as code
docs/decisions                    Architecture Decision Records
```

## Decisions and lessons

- [001: PostgreSQL](docs/decisions/001-postgresql.md)
- [002: Commit-reveal draw](docs/decisions/002-commit-reveal-draw.md)
- [003: Concurrency strategy](docs/decisions/003-concurrency-strategy.md)
- [004: Stateless JWT and in-memory rate limits](docs/decisions/004-jwt-and-rate-limiting.md)
- [Issues log](docs/issues-log.md): real bugs found while building, with cause, fix and lesson

## Limitations

- **Tokens can't be revoked** before they expire (up to 1 hour), and a role change applies from the next login. Fix: short-lived access tokens plus refresh tokens stored server-side.
- **Rate limits are per instance.** With several instances, each counts separately. Fix: Bucket4j's Redis backend.
- **One entry per *account*, not per *person*.** Someone can make many accounts (sign-up is rate-limited per IP, which only slows this). Fix: verify a phone number or national id.
- The secret draw seed is readable in the database before the draw (ADR 002).

## Roadmap

- Refresh tokens and logout (token revocation).
- Verified identity (phone / national id) for real one-person-one-entry.
- Shared rate limits in Redis for multiple instances.
- Kafka: `DrawCompleted` and `OfferExpired` events; a notification service emails winners.
- Public randomness beacon ([drand](https://drand.love)) mixed into the seed (ADR 002).
- Payments: a provider in test mode behind `confirm`, with idempotency keys.

## Troubleshooting

- **`PKIX path building failed` while Maven downloads (Windows, behind antivirus or a proxy that inspects
  HTTPS):** let Java use the Windows certificate store for your user (run once, then reopen the terminal and IDE):

  ```bash
  setx MAVEN_OPTS "-Djavax.net.ssl.trustStoreType=Windows-ROOT"
  ```

  This used to live in `.mvn/jvm.config`, but that broke Linux builds (CI and Docker). See the issues log.
- **`docker build` fails at `dependency:go-offline` with a certificate error:** same cause, inside the
  container. Build on a network without HTTPS inspection, or let CI build the image.
- **`Unable to establish loopback connection` on startup (Windows):** add
  `-Djdk.net.unixdomain.tmpdir=<a short local folder>` to the JVM options.
- **Port 5433 already in use:** change the left side of `"5433:5432"` in `docker-compose.yml` and set `DB_URL`.
