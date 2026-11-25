# Development Log

## 2026-11-25: Milestone 0, project foundation

**Done**
- Created monorepo: `backend/`, `frontend/`, `infrastructure/`, `docs/`; initialised git (branch `main`).
- Backend: Spring Boot 4.2.0, Java 21, Maven wrapper. Starters: webmvc, security, data-jpa, validation,
  actuator, flyway (+ flyway-database-postgresql), PostgreSQL driver, Lombok; tests: webmvc-test,
  security-test, Testcontainers PostgreSQL.
- Security baseline (deny by default), `/api/v1/system/ping`, Actuator health with probes.
- Flyway `V1__baseline.sql` (no business tables on purpose).
- Docker Compose for PostgreSQL 17 with healthcheck, named volume, localhost-only port; `.env.example`.
- Frontend: Vite 8 + React 19 + TypeScript, Tailwind CSS 4, React Router, TanStack Query, Axios, Zod,
  React Hook Form (+ resolvers), Lucide. Feature-based folders, `@/` alias, Vite proxy to backend.

**Verified (real runs, not assumed)**
- `./mvnw test`: 4 tests, 0 failures (Testcontainers PostgreSQL 17):
  health is UP, Flyway at version 1, ping is public, unknown endpoint returns 403.
- `docker compose ... up -d`: container `opspilot-postgres` healthy.
- `./mvnw spring-boot:run` against Compose DB: started in ~3 s, Flyway "Successfully applied 1 migration … now at version v1",
  `flyway_schema_history` row `1 | baseline | t`, `/actuator/health` UP with `db` UP, `/api/v1/customers` → 403, zero WARN lines.
- `npm run build` (tsc + vite build) passes; `npm run lint` clean.
- Headless browser check on `npm run dev`: page renders, backend card shows "opspilot-backend is ok" through the proxy,
  Tailwind styles applied (h1 = 30px), clicking "About" routes to `/about`, unknown URL shows 404 page, no console errors.

**Pending / known items**
- shadcn/ui not installed yet (added with the first real UI screen).
- React Hook Form installed but unused until the first form (login).
- No GitHub remote yet; code is stored in the project files.
- Frontend JS bundle ~490 kB (155 kB gzipped); code splitting per layout later.
