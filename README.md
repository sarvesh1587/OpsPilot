# OpsPilot

Multi-tenant **Field Service Management SaaS** platform for service organizations
(AC maintenance, elevator maintenance, industrial machinery repair, ...).

> Status: **Milestones 0-41 complete.** Backend: every feature (auth, organizations, employees, customers, equipment, service requests, work orders, scheduling, inventory, billing, notifications, reports, hardening, CI/containers/observability). Frontend: a screen for every feature, for all five roles (office, technician on a phone, customer portal, platform admin). AWS Terraform is written and tested offline, **not applied**.
> Business modules not started yet. See [docs/IMPLEMENTATION_ROADMAP.md](docs/IMPLEMENTATION_ROADMAP.md).

## Live demo

**https://opspilot15.vercel.app** (free hosting: if nobody used it for a while, the first page can take about a minute to wake up)

Sign in with organization code **`demo`** and password **`OpsPilotDemo@2026`**. Each login shows a different role:

| Role | Email | What to try |
|------|-------|-------------|
| Admin | `priya@demo.example` | customers, employees, invoices, inventory, reports, settings |
| Manager | `ravi@demo.example` | approve service request SR-000002, schedule, map |
| Technician (best on a phone) | `tara@demo.example` | accept job WO-000002, today's route |
| Technician | `arjun@demo.example` | technician view with no jobs yet |
| Customer portal | `meera@demo.example` | raise a request, accept quote QT-000001, see the part-paid invoice |

All demo data is made up (every email ends in `.example`). Frontend on Vercel, Spring Boot API on Render (Docker), PostgreSQL on Neon; every push to `main` deploys after CI passes (`render.yaml`, `frontend/vercel.json`).

## Repository layout

```
OpsPilot/
├── backend/          Spring Boot 4 (Java 21) modular monolith, Maven
├── frontend/         React 19 + TypeScript + Vite + Tailwind CSS
├── infrastructure/   Local Docker Compose (profiles: db / app / observability) and AWS Terraform
│   ├── terraform/       VPC, ALB, ECS Fargate, RDS, Secrets Manager; RUNBOOK.md has the deploy steps
│   ├── docker/docker-compose.yml
│   └── observability/   Prometheus scrape config, Grafana datasource
├── .github/workflows/ci.yml   CI: backend tests, frontend lint+build, image build (no deploy)
├── docs/             Architecture, decisions, roadmap, dev log, learning notes
├── .env.example      Template for local secrets (copy to .env, never commit .env)
└── README.md
```

## Prerequisites

| Tool | Version used in Milestone 0 |
|------|-----------------------------|
| JDK | 21 |
| Node.js | 22.x (npm 10) |
| Docker + Docker Compose | Docker 29, Compose v2+ |
| Maven | not required (use the bundled `./mvnw` wrapper) |

## Run locally

All commands are run from the repository root unless stated otherwise.

### 1. Create your local secrets file

```bash
cp .env.example .env
# then edit .env:
#   POSTGRES_PASSWORD / DB_PASSWORD   same value, your choice
#   JWT_SECRET                        openssl rand -base64 48
#   OPSPILOT_BOOTSTRAP_SUPER_ADMIN_*  optional, creates the first platform admin on startup
#   OPSPILOT_DEMO_PASSWORD            optional, only for the demo data script and browser tests below
```

### 2. Start PostgreSQL

```bash
docker compose --env-file .env -f infrastructure/docker/docker-compose.yml up -d
docker compose --env-file .env -f infrastructure/docker/docker-compose.yml ps     # should say "healthy"
```

Stop it with `... down` (data kept) or `... down -v` (data deleted).

### 3. Run the backend (port 8080)

```bash
cd backend
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run
```

Check it:

```bash
curl http://localhost:8080/actuator/health        # {"status":"UP", ... "db":{"status":"UP"} ...}
curl http://localhost:8080/api/v1/system/ping     # {"service":"opspilot-backend","status":"ok",...}
```

Log in as the bootstrapped super admin (cookie jar keeps the refresh cookie):

```bash
curl -c jar.txt -H 'Content-Type: application/json' \
  -d '{"email":"<bootstrap email>","password":"<bootstrap password>"}' \
  http://localhost:8080/api/v1/platform/auth/login
curl -H "Authorization: Bearer <accessToken from above>" http://localhost:8080/api/v1/auth/me
curl -b jar.txt -c jar.txt -X POST http://localhost:8080/api/v1/auth/refresh
```

### 4. Run the frontend (port 5173)

```bash
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. The "Backend connection" card turns green when the backend is running.

### 4b. Fill it with demo data (optional, local only)

With the backend running and `OPSPILOT_BOOTSTRAP_SUPER_ADMIN_*` + `OPSPILOT_DEMO_PASSWORD` set in `.env`:

```bash
node scripts/seed-demo.mjs          # registers organization "demo" through the API
node scripts/seed-demo.mjs acme     # a second organization, e.g. to see tenant isolation
```

It creates a small, clearly fake company (emails end in `.example`): admin `priya@demo.example`, manager `ravi@…`,
technicians `tara@…` / `arjun@…`, customer login `meera@…` (Hotel Lakeview), all with `OPSPILOT_DEMO_PASSWORD`; three
pieces of equipment, stock in a store and a van, one finished job with a part-paid invoice, one request waiting for
approval and one job waiting for Tara. It only talks to `localhost` and stops if the organization already exists.

### 5. Tests and builds

```bash
cd backend && ./mvnw test        # integration tests; needs Docker running (Testcontainers)
cd frontend && npm run build     # TypeScript type check + production build
cd frontend && npm run lint      # oxlint
cd frontend && npm test          # Vitest component and unit tests
cd frontend && npm run e2e       # Playwright browser + accessibility (axe) tests against the running backend
```

Browser tests (`frontend/e2e`) need PostgreSQL + backend running and the same `.env` values as the demo script. Each
run registers a fresh organization (`e2e…`) with the demo story and walks it: manager approves and schedules, technician
accepts on a phone-sized screen, customer sees what is still to pay and is sent home from an office page, a login is
refused under another organization code, the platform admin finds the new organization. First time on a machine:
`npx playwright install chromium`.

### 6. Run everything in containers (optional)

```bash
# backend image (prod profile) + PostgreSQL; set JWT_SECRET in .env first
docker compose --env-file .env -f infrastructure/docker/docker-compose.yml --profile app up -d --build
curl http://localhost:8080/readyz          # {"status":"UP"}

# + Prometheus (http://localhost:9090) and Grafana (http://localhost:3000, user admin, GRAFANA_ADMIN_PASSWORD from .env)
docker compose --env-file .env -f infrastructure/docker/docker-compose.yml --profile app --profile observability up -d
```

Metrics are served on port 8081 inside the compose network only (`/actuator/prometheus`); the API port refuses them.

## Documentation

| File | Purpose |
|------|---------|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System architecture and module boundaries |
| [docs/DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md) | Schema conventions and table design |
| [docs/API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) | REST API contracts |
| [docs/IMPLEMENTATION_ROADMAP.md](docs/IMPLEMENTATION_ROADMAP.md) | Milestones and their status |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Architecture decision log |
| [docs/DEVELOPMENT_LOG.md](docs/DEVELOPMENT_LOG.md) | What was done, when, and what was verified |
| [docs/learning/milestone-0.md](docs/learning/milestone-0.md) | Learning walkthrough + practice task for Milestone 0 |
| [docs/learning/milestone-1.md](docs/learning/milestone-1.md) | Error handling + schema design walkthrough, practice tasks |
| [docs/learning/milestone-2.md](docs/learning/milestone-2.md) | Authentication walkthrough (JWT, refresh rotation), practice tasks |
| [docs/learning/milestone-3.md](docs/learning/milestone-3.md) | Tenant onboarding, invitations, pagination, tenant isolation |
| [docs/learning/milestone-4.md](docs/learning/milestone-4.md) | Employee management, last-admin rule, events, cross-tenant tests |
| [docs/learning/milestone-5.md](docs/learning/milestone-5.md) | Customers, link tables, module APIs, customer portal |
| [docs/learning/milestone-6.md](docs/learning/milestone-6.md) | Assets, composite FKs in action, partial unique index, NULL parameters |
| [docs/learning/milestone-7.md](docs/learning/milestone-7.md) | Service requests, state machines, gap-free numbering under concurrency |
| [docs/learning/milestone-8.md](docs/learning/milestone-8.md) | Work orders, aggregates, two state machines, pessimistic locking |
| [docs/learning/milestone-9.md](docs/learning/milestone-9.md) | Scheduling, exclusion constraints, time zones, a bug the tests caught |
| [docs/learning/milestone-10.md](docs/learning/milestone-10.md) | Inventory, stock ledger, atomic deduction, append-only trigger, lock order |
| [docs/learning/milestone-11.md](docs/learning/milestone-11.md) | Billing, money rounding, invoice numbering, partial payments under concurrency |
| [docs/learning/milestone-12.md](docs/learning/milestone-12.md) | Notifications, domain events, transactional outbox, SKIP LOCKED worker, retries |
| [docs/learning/milestone-13.md](docs/learning/milestone-13.md) | Reporting SQL, FILTER aggregates, time-zone day ranges, aging buckets |
| [docs/learning/milestone-14.md](docs/learning/milestone-14.md) | Brute-force protection, REQUIRES_NEW, dead letters, when (not) to add Redis/Kafka |
| [docs/learning/milestone-15.md](docs/learning/milestone-15.md) | Docker image layers, Compose profiles, Prometheus metrics and cardinality, CI pipeline |
| [docs/learning/milestone-16.md](docs/learning/milestone-16.md) | Terraform basics, AWS networking and security groups, secrets outside state, offline infra tests |
| [docs/learning/milestone-17.md](docs/learning/milestone-17.md) | Access token in memory, single-flight refresh, route guards, React Testing Library |
| [docs/learning/milestone-18.md](docs/learning/milestone-18.md) | Deadlock test, safe token cleanup, secrets-free invitation emails, list/detail/dialog screens |
| [docs/learning/milestone-19.md](docs/learning/milestone-19.md) | Office screens for requests, jobs and the week board; time zones |
| [docs/learning/milestone-20.md](docs/learning/milestone-20.md) | Phone-first technician app |
| [docs/learning/milestone-21.md](docs/learning/milestone-21.md) | Customer portal, IDOR, money formatting |
| [docs/learning/milestone-22.md](docs/learning/milestone-22.md) | Equipment screens |
| [docs/learning/milestone-23.md](docs/learning/milestone-23.md) | Inventory screens and the bug a browser test caught |
| [docs/learning/milestone-24.md](docs/learning/milestone-24.md) | Billing screens: drafts, issue, payments |
| [docs/learning/milestone-25.md](docs/learning/milestone-25.md) | Reports |
| [docs/learning/milestone-26.md](docs/learning/milestone-26.md) | Platform organizations screens |
