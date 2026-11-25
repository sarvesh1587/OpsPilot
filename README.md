# OpsPilot

Multi-tenant **Field Service Management SaaS** platform for service organizations
(AC maintenance, elevator maintenance, industrial machinery repair, ...).

> Status: **Milestone 0 complete; Milestone 1 in review** (error handling built, identity schema and
> API contracts drafted). No authentication or business modules exist yet. See [docs/IMPLEMENTATION_ROADMAP.md](docs/IMPLEMENTATION_ROADMAP.md).

## Repository layout

```
OpsPilot/
├── backend/          Spring Boot 4 (Java 21) modular monolith, Maven
├── frontend/         React 19 + TypeScript + Vite + Tailwind CSS
├── infrastructure/   Local Docker Compose today; Terraform / CI later
│   └── docker/docker-compose.yml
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
# then edit .env and set your own POSTGRES_PASSWORD / DB_PASSWORD (same value)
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

### 4. Run the frontend (port 5173)

```bash
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. The "Backend connection" card turns green when the backend is running.

### 5. Tests and builds

```bash
cd backend && ./mvnw test        # integration tests; needs Docker running (Testcontainers)
cd frontend && npm run build     # TypeScript type check + production build
cd frontend && npm run lint      # oxlint
```

## Documentation

| File | Purpose |
|------|---------|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System architecture and module boundaries |
| [docs/DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md) | Schema design (pending, Milestone 1) |
| [docs/API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) | REST API contracts |
| [docs/IMPLEMENTATION_ROADMAP.md](docs/IMPLEMENTATION_ROADMAP.md) | Milestones and their status |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Architecture decision log |
| [docs/DEVELOPMENT_LOG.md](docs/DEVELOPMENT_LOG.md) | What was done, when, and what was verified |
| [docs/learning/milestone-0.md](docs/learning/milestone-0.md) | Learning walkthrough + practice task for Milestone 0 |
| [docs/learning/milestone-1.md](docs/learning/milestone-1.md) | Error handling + schema design walkthrough, practice tasks |
