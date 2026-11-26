# OpsPilot Architecture

_Last updated: 2026-11-25 (Milestone 3)_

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
├── auth/                      login, platform login, refresh, logout, me; JWT issuing; refresh tokens; SUPER_ADMIN bootstrap
├── common/                    cross-cutting code shared by all modules
│   ├── config/SecurityConfig  JWT resource server, URL rules, role hierarchy, BCrypt
│   ├── security/              CurrentUser (from JWT), CurrentUserProvider, SecureTokens
│   ├── validation/            custom Bean Validation annotations (@ValidTimeZone)
│   ├── web/                   PageResponse, Pageables (sort whitelist, size cap)
│   ├── exception/             ErrorCode, OpsPilotException family, GlobalExceptionHandler (RFC 9457)
│   └── persistence/           BaseEntity (UUIDv7 id, audit columns, version), JpaAuditingConfig, TenantCounters
├── system/                    technical endpoints (ping)
├── tenant/                    Tenant entity + SUPER_ADMIN API: create (with admin invitation), list, get, status
├── user/                      User entity, invitations, employee management, CustomerLoginService + EmployeeDirectory (public APIs)
├── customer/                  customers, customer_users link, staff API, customer portal, CustomerDirectory (public API)
├── asset/                     equipment at customers, staff API, portal assets, AssetDirectory (public API)
├── servicerequest/            service requests: portal raise/cancel, staff log/review, ServiceRequestDirectory (public API)
├── workorder/                 work orders + assignments (aggregate), staff / technician / portal APIs, scheduling
│
│   planned modules (not created yet):
├── inventory/  billing/  notification/  reporting/
```

Inside a module the flow is **Controller → Service → Repository → Database**:

- **Controller**: HTTP only (validation of input DTOs, status codes). No business logic.
- **Service**: business rules and `@Transactional` boundaries.
- **Repository**: Spring Data JPA data access, always tenant-scoped for tenant-owned data.
- **DTOs** cross the API boundary; JPA entities are never returned directly.

Module rule: a module talks to another module through that module's **service API**, never by
reaching into its repositories. This keeps a clean path to splitting a module out later if ever needed.

When a module must **react** to something another module did, the publisher raises a Spring `ApplicationEvent`
instead of calling the other module (D-026). Example: `user` publishes `UserDeactivatedEvent`; `auth` listens and revokes
that user's refresh tokens. The listener is synchronous and runs in the publisher's transaction, so both changes commit
or roll back together. The `user` module doesn't even know refresh tokens exist.

Calls between modules use **public services with `MANDATORY` propagation** when they must be part of the caller's unit
of work. Example: `customer.CustomerService.inviteLogin` calls `user.CustomerLoginService.invite` (creates the CUSTOMER
user + invitation) and then saves the `customer_users` link, all in one transaction. The customer module gets a read-only
`LoginAccount` record back, never the `User` entity.

## 3. Multi-tenancy

- Shared PostgreSQL database, shared schema, `tenant_id` column on every tenant-owned table.
- Tenant identity comes **only** from the authenticated principal (JWT), never from request bodies or query params.
- `SUPER_ADMIN` works at platform level; all other roles are confined to their tenant.
- Database constraints (composite foreign keys including `tenant_id`) will block cross-tenant references.
- Automated tests prove that tenant A cannot read or modify tenant B's data.
- **In code (D-023, proposed):** tenant-owned repositories extend Spring Data's bare `Repository` and declare only
  tenant-scoped methods (`findByIdAndTenantId`, ...), so an unscoped query does not compile. Services take the tenant
  from `CurrentUserProvider`, never from input. Platform data (`tenants`) and identity lookups for login are the
  documented exceptions. Applied so far: `UserInvitationRepository`, `TenantUserRepository` (employee management).

## 4. Security (Milestone 2)

```
Browser --Authorization: Bearer <JWT>--> BearerTokenAuthenticationFilter
          verify HS256 signature, exp, iss  -> JwtAuthenticationToken (ROLE_<role>)
          URL rules: public | /api/v1/platform/** SUPER_ADMIN | /api/v1/** authenticated | rest denied
          -> Controller -> Service (CurrentUserProvider gives userId, tenantId, role)
```

- Stateless, no form login, no HTTP basic, no server sessions.
- Access token: JWT, 15 min, in memory on the client. Refresh token: random 256-bit value, 7 days, HttpOnly +
  Secure + SameSite=Strict cookie on `/api/v1/auth`, stored server-side only as SHA-256; rotated on every refresh,
  reuse revokes the whole family.
- **Tenant identity comes only from the `tid` claim** via `CurrentUserProvider`.
- Role hierarchy `ADMIN > MANAGER`. `@EnableMethodSecurity` for fine-grained `@PreAuthorize` rules.
- Passwords: BCrypt cost 12. Login failures return one identical message; unknown users still run a BCrypt check.
- 401/403 from the filter chain are rendered by `GlobalExceptionHandler` (same Problem Details format).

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

One React app, feature-based structure, two areas: `/platform` (SUPER_ADMIN) and `/app` (organization users), both in
one responsive `AppLayout` whose menu depends on the role (Milestone 17).

```
frontend/src
├── main.tsx              mounts React
├── app/                  AppProviders (TanStack Query, AuthProvider, Router), router table
├── layouts/              AppLayout (header, bell, role menu; sidebar on desktop, slide-in menu on phones)
├── pages/                Login, AcceptInvitation, Dashboard, NotFound / ComingSoon
├── features/<feature>/   api/ (Axios calls + Zod schemas + query hooks), components/
└── shared/               api/ (httpClient with token + single-flight refresh, problem parsing), auth/ (session,
                          guards), ui/ (form fields, buttons, alerts)
```

Screens per role (Milestones 18-26), all under `/app` unless noted:

| Role | Screens |
|------|---------|
| ADMIN, MANAGER | dashboard numbers, service requests, work orders, week schedule, customers (+ their equipment and portal logins), equipment, inventory (stock, items, stores/vans, ledger), invoices, reports, employees |
| TECHNICIAN (phone-first) | today, my jobs (accept/decline/start/complete, parts), my schedule |
| CUSTOMER | service requests, visits, equipment, invoices (`/app/portal/...`) |
| SUPER_ADMIN | organizations (`/platform`) |

Notification links from the backend (`/technician/jobs/..`, `/portal/..`, `/inventory/stock?itemId=`) are these routes
under `/app`. All dates and times use the organization's time zone (D-058). Amounts are always the server's (D-038, D-062).

Session (D-054): access token only in memory, refresh token only in the HttpOnly cookie, one shared refresh call.
Backend authorization is the source of truth. Frontend route guards are only UX.

## 8. Running in containers and observability (Milestone 15)
- One backend image (`backend/Dockerfile`), configured only through environment variables and the `prod` profile.
- Two ports: **8080** API (behind the load balancer; `/livez` `/readyz` for its health checks) and **8081** management
  (`/actuator/**`, Prometheus scrape), never public (D-046).
- Metrics: Boot's HTTP/JVM/pool metrics + a few business counters without tenant labels (D-047). Logs: JSON (ECS) on
  stdout, collected by whatever runs the container.
- Local stack via Compose profiles (D-049); CI builds and tests everything but deploys nothing (D-050).
