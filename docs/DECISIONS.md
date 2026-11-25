# Architecture Decision Log

Approved decisions from the project brief are recorded here, plus every decision made during
implementation. A decision is never silently changed: a new entry supersedes an old one with a reason.

| # | Date | Decision | Status |
|---|------|----------|--------|
| D-001 | 2026-11-25 | Modular monolith, feature-based packages | Approved (brief) |
| D-002 | 2026-11-25 | Multi-tenancy: shared DB, shared schema, `tenant_id` | Approved (brief) |
| D-003 | 2026-11-25 | Monorepo: backend / frontend / infrastructure / docs | Accepted |
| D-004 | 2026-11-25 | Spring Boot 4.2.0 on Java 21 | Accepted |
| D-005 | 2026-11-25 | PostgreSQL 17 for local Docker | Accepted |
| D-006 | 2026-11-25 | Secrets in git-ignored `.env`, shared by Compose and the backend `local` profile | Accepted |
| D-007 | 2026-11-25 | Flyway owns schema, Hibernate `ddl-auto: validate`, `open-in-view: false` | Accepted |
| D-008 | 2026-11-25 | Security deny-by-default until auth milestone | Accepted |
| D-009 | 2026-11-25 | Actuator for health; small `/api/v1/system/ping` for frontend connectivity | Accepted |
| D-010 | 2026-11-25 | Vite dev proxy instead of CORS for local development | Accepted |
| D-011 | 2026-11-25 | Integration tests use Testcontainers PostgreSQL, not H2 | Accepted |

---

### D-003 Monorepo
**Context:** Backend, frontend, infra and docs change together (an API change touches backend, frontend and docs).
**Options:** separate repos per part / one monorepo.
**Decision:** one repository with four top-level folders.
**Why:** one PR can change API + UI + docs atomically; simpler for a single developer; CI can still build each folder separately.

### D-004 Spring Boot 4.2.0
**Context:** Brief asks for the latest stable 4.x compatible with Java 21.
**Decision:** 4.2.0 (GA on Maven Central, 2026-11-19). 4.1.3 was the fallback if 4.2.0 had caused problems; it did not.
**Note:** Boot 4 split auto-configuration into smaller modules, so we use `spring-boot-starter-webmvc`
(not `-web`) and `spring-boot-starter-flyway` (not bare `flyway-core`), and the matching `-test` starters.

### D-005 PostgreSQL 17
Current stable major supported by Spring Boot 4.2 / Flyway. Image `postgres:17-alpine` (small). The same
major version is used in Testcontainers so tests match local dev. AWS RDS supports 17 for the later deployment.

### D-006 `.env` file
**Decision:** `.env.example` is committed with placeholder values; each developer copies it to `.env`.
Docker Compose reads it via `--env-file .env`; the backend `local` profile reads it with
`spring.config.import: optional:file:../.env[.properties]`. Real environment variables override it.
**Why:** one place for local secrets, zero secrets in git, and the same `${DB_*}` variables work unchanged in prod.

### D-007 Schema ownership
Hibernate auto-DDL is convenient but unreviewable and dangerous in production. Flyway migrations are
versioned SQL that is reviewed in PRs and applied identically everywhere. `open-in-view: false` avoids
lazy-loading queries firing from controllers/JSON serialization (hidden N+1 problems).

### D-008 Deny by default
Without auth, the safest default is that every endpoint is blocked unless explicitly listed as public.
The default generated in-memory user is disabled to avoid a confusing random password in logs.

### D-009 Health endpoint
Actuator `/actuator/health` already checks the DB connection and supports liveness/readiness probes,
which AWS ALB/ECS will use later. Writing our own DB health check would duplicate it. `/api/v1/system/ping`
is a tiny business-API-style endpoint used to verify the frontend → backend path.

### D-010 Vite proxy
In dev the browser loads the app from `:5173` and Vite forwards `/api` to `:8080`, so there is no
cross-origin request. Production CORS (or same-domain hosting behind the ALB) will be decided in the deployment milestone.

### D-011 Testcontainers
H2 behaves differently from PostgreSQL (SQL dialect, constraints, types). Testing on a real PostgreSQL
catches the bugs that matter for multi-tenancy constraints. Cost: tests need Docker running.
