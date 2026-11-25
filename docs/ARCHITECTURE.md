# OpsPilot Architecture

_Last updated: 2026-11-25 (Milestone 1)_

## 1. High-level view

```
Browser (React SPA)
   │  HTTPS / JSON
   ▼
Spring Boot backend (modular monolith)
   │  JDBC (HikariCP pool)
   ▼
PostgreSQL (shared database, shared schema, tenant_id per tenant-owned row)
```

Redis, Kafka, object storage (S3) and email are **not** part of the system yet. They are added
only when a milestone needs them (see DECISIONS.md).

In local development, Vite's dev server proxies `/api` and `/actuator` to `localhost:8080`, so the
browser sees one origin and no CORS configuration is needed yet.

## 2. Backend: modular monolith

One deployable Spring Boot application, organised **by feature (business module)**, not by
technical layer. Each module owns its controllers, services, repositories, entities and DTOs.

```
com.opspilot
├── OpsPilotApplication        entry point
├── common/                    cross-cutting code shared by all modules
│   ├── config/SecurityConfig  security baseline (deny by default, errors via GlobalExceptionHandler)
│   ├── exception/             ErrorCode, OpsPilotException family, GlobalExceptionHandler (RFC 9457)
│   └── persistence/           BaseEntity (UUIDv7 id, audit columns, version), JpaAuditingConfig
├── system/                    technical endpoints (ping)
├── tenant/                    Tenant entity, TenantStatus, TenantRepository (no API yet)
├── user/                      User entity, UserRole, UserStatus, UserRepository (no API yet)
│
│   planned modules (not created yet):
├── auth/  customer/  asset/  servicerequest/  workorder/
├── technician/  scheduling/  inventory/  billing/  notification/  reporting/
```

Inside a module the flow is **Controller → Service → Repository → Database**:

- **Controller**: HTTP only (validation of input DTOs, status codes). No business logic.
- **Service**: business rules and `@Transactional` boundaries.
- **Repository**: Spring Data JPA data access, always tenant-scoped for tenant-owned data.
- **DTOs** cross the API boundary; JPA entities are never returned directly.

Module rule: a module talks to another module through that module's **service API**, never by
reaching into its repositories. This keeps a clean path to splitting a module out later if ever needed.

## 3. Multi-tenancy (design intent, implementation in later milestones)

- Shared PostgreSQL database, shared schema, `tenant_id` column on every tenant-owned table.
- Tenant identity comes **only** from the authenticated principal (JWT), never from request bodies or query params.
- `SUPER_ADMIN` works at platform level; all other roles are confined to their tenant.
- Database constraints (composite foreign keys including `tenant_id`) will block cross-tenant references.
- Automated tests will prove that tenant A cannot read or modify tenant B's data.

## 4. Security baseline (Milestone 0)

- Stateless (`SessionCreationPolicy.STATELESS`), no form login, no HTTP basic.
- CSRF disabled because the API will use bearer tokens, not cookies.
- **Deny by default**: only `/actuator/health/**` and `/api/v1/system/ping` are public. Every other
  URL returns 403 until authentication is built.
- Spring Boot's auto-generated in-memory user is disabled.

## 5. Configuration and secrets

| File | Used for |
|------|----------|
| `application.yml` | Shared settings. DB credentials are `${DB_URL}`, `${DB_USERNAME}`, `${DB_PASSWORD}` placeholders. |
| `application-local.yml` | Default profile `local`: imports the repo-root `.env` file and shows health details. |
| `.env` (git-ignored) | Real local values. Created from `.env.example`. |

Production will set `SPRING_PROFILES_ACTIVE=prod` and inject secrets as environment variables.

## 6. Database schema management

- **Flyway** owns the schema (`backend/src/main/resources/db/migration`).
- Hibernate runs with `ddl-auto: validate`: it checks entities against the schema but never changes it.
- `open-in-view: false` so database access happens only inside the service layer.
- Applied migrations are never edited; changes always go in a new `V<n>__description.sql`.

## 7. Frontend

One React app, feature-based structure, role-specific layouts later.

```
frontend/src
├── main.tsx              mounts React
├── index.css             Tailwind import
├── app/                  AppProviders (TanStack Query, Router), router table
├── layouts/              RootLayout (temporary); later Admin / Employee / Technician / Customer layouts
├── pages/                route-level screens (Home, About, NotFound)
├── features/<feature>/   api/ (Axios calls + Zod schemas + query hooks), components/
└── shared/               code used by many features (httpClient)
```

Backend authorization is the source of truth. Frontend route guards are only UX.
