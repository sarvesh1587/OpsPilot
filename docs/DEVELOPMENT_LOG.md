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

## 2026-11-25: Milestone 1, core schema design + API foundations

**Done**
- `common/exception`: `ErrorCode`, `OpsPilotException` and three subclasses
  (`ResourceNotFoundException` 404, `ConflictException` 409, `BusinessRuleViolationException` 422),
  `GlobalExceptionHandler` producing RFC 9457 Problem Details with `code`, `timestamp`, `errors`.
- `SecurityConfig`: 401/403 from the filter chain now go through the same handler; anonymous requests to
  protected URLs return `401 UNAUTHENTICATED` (previously an empty `403`).
- Decision D-012 approved by Sarvesh: email unique per organization.
- Drafted identity schema (tenants, users, refresh_tokens) in DATABASE_DESIGN.md and auth + tenant API contracts
  in API_DOCUMENTATION.md. Proposed D-013, D-014, D-016 for review.

**Verified**
- `./mvnw test`: 11 tests, 0 failures (7 new `GlobalExceptionHandlerTest` slice tests + 4 integration tests).
- Draft DDL executed on PostgreSQL 17 in a throwaway database: tables created; constraint checks behaved as designed
  (same email in two tenants allowed; duplicate email in one tenant, duplicate super-admin email, ADMIN without tenant,
  SUPER_ADMIN inside a tenant, upper-case email, invalid organization code and unknown role all rejected).
  Throwaway database dropped afterwards.

**Review:** Sarvesh replied "next", taken as approval of the schema, contracts, D-013, D-014, D-016.

**Implementation after approval**
- `V2__create_tenants_and_users.sql` (exactly the approved DDL).
- `common/persistence`: `BaseEntity` (UUIDv7 id, audit columns, `@Version`, proxy-safe equals/hashCode),
  `JpaAuditingConfig` (auditor empty until Milestone 2).
- `tenant`: `Tenant`, `TenantStatus`, `TenantRepository`. `user`: `User`, `UserRole`, `UserStatus`, `UserRepository`.
  Entities have no public setters; factories enforce "SUPER_ADMIN <=> no tenant" in Java as well as in the DB.
- Added `spring-boot-starter-data-jpa-test` for repository slice tests.

**Verified**
- `./mvnw test`: 20 tests, 0 failures (4 integration, 7 error-handler slice, 9 new `IdentityPersistenceTest`
  on Testcontainers PostgreSQL: UUIDv7 ids, audit columns, lower-casing, tenant code format, duplicate code,
  same email in two tenants allowed, duplicate email in one tenant rejected, cross-tenant lookup returns empty,
  super-admin uniqueness).
- Hibernate `ddl-auto: validate` passed, so entities match the migrated schema.
- Local run against Docker PostgreSQL: Flyway "Migrating schema to version 2 … Successfully applied 1 migration";
  `\dt` shows `tenants`, `users`, `flyway_schema_history`.

**Pending**
- No API endpoints for tenants/users yet (Milestone 2 auth, Milestone 3 tenant management).
- Tenant-scoping enforcement strategy (Milestone 3).

## 2026-11-25: Milestone 2, authentication (backend)

**Done**
- `spring-boot-starter-oauth2-resource-server`; `JwtConfig` (HS256 encoder/decoder, issuer check, role claim → authority).
- `V3__create_refresh_tokens.sql`; `RefreshToken`, `RefreshTokenRepository` (pessimistic lock on lookup, bulk family revoke),
  `RefreshTokenService` (issue, rotate, reuse detection with `noRollbackFor`, revoke).
- `AuthService` + `AuthController`: login, platform login, refresh, logout, me, per the approved contract.
- `SecurityConfig`: resource server, URL rules (public / platform SUPER_ADMIN / authenticated), role hierarchy, BCrypt(12).
- `CurrentUser` + `CurrentUserProvider`; JPA auditing now fills `created_by` / `updated_by` from the JWT.
- `SuperAdminBootstrap` (env-driven, idempotent). `AuthProperties` validated at startup. `Clock` bean.
- New env vars in `.env.example`: `JWT_SECRET`, `OPSPILOT_BOOTSTRAP_SUPER_ADMIN_EMAIL/PASSWORD`.

**Verified**
- `./mvnw test`: 39 tests, 0 failures (15 new auth integration tests, 4 new Mockito unit tests).
  First run surfaced two test bugs, both fixed: Flyway test hard-coded version "2" (now asserts nothing pending), and
  `Jwt.getIssuer()` converts `iss` to a URL (test now reads the claim as a string).
- Manual run against Docker PostgreSQL: Flyway migrated to v3, bootstrap logged "Created initial super admin",
  platform login 200 with `Set-Cookie ... Secure; HttpOnly; SameSite=Strict; Path=/api/v1/auth`, `/me` 200,
  wrong password 401 Problem Details, refresh 200, logout 204, refresh after logout 401.

**Pending**
- Login rate limiting / account lockout (planned with Redis).
- Scheduled cleanup of expired refresh tokens.
- Frontend login screen and token handling.

## 2026-11-25: Milestone 3, tenant management (backend)

**Decisions:** D-022 invitation link (approved by Sarvesh); D-023 compile-safe tenant repositories (proposed, awaiting
answer; applied to invitations); D-024 pagination rules.

**Done**
- `V4__create_user_invitations.sql`: `INVITED` status, nullable password only while invited, `user_invitations` with
  composite FK `(tenant_id, user_id)`.
- `common/web` `PageResponse` + `Pageables`; `common/validation` `@ValidTimeZone`; `common/security` `SecureTokens`
  (refresh tokens refactored onto it); `InvalidRequestException`; optimistic-lock failures → 409.
- `tenant`: `TenantService`, `PlatformTenantController` (create, list, get, status), DTOs.
- `user`: `UserInvitation`, `UserInvitationRepository` (bare `Repository`), `UserInvitationService`
  (`MANDATORY` propagation for invite, accept with row lock), `InvitationController`, `InvitationProperties`.
- `User`: `createInvitedTenantUser`, `acceptInvitation`; login treats INVITED users like wrong credentials.

**Verified**
- `./mvnw test`: 57 tests, 0 failures. New: 10 `PlatformTenantIntegrationTest` (list/sort/size cap/filter, get/404,
  suspend blocks login, stale version 409, tenant ADMIN 403, anonymous 401) and 8 `TenantOnboardingIntegrationTest`
  (create + invite, invited admin can't log in until accept, link single-use, expired/unknown link, short password,
  duplicate code 409 with nothing half-created, field errors, tenant ADMIN 403, composite FK blocks cross-tenant row).

**Pending**
- Resend/revoke invitation endpoint (Milestone 4, with employee invitations).
- Sending invitation emails (Spring Mail milestone); for now the SUPER_ADMIN copies the link.
- Frontend screens for platform admin and accept-invitation.

## 2026-11-25: Milestone 4, employee management (backend)

**Done**
- `user`: `TenantUserRepository` (bare `Repository`, tenant-scoped search, `lockActiveAdmins` row lock), `EmployeeService`,
  `EmployeeController` (`/api/v1/users`), DTOs, `UserDeactivatedEvent`; `User.changeRole`.
- Invitations: `reissue` (revokes open links, issues a new one) for "resend invitation".
- `auth`: `SessionRevocationListener` + `RefreshTokenRepository.revokeAllForUser`.
- `CurrentUser.requireTenantId()` (a token without a tenant can't reach tenant code).
- Responses use `saveAndFlush` so the returned `version` is the new one.

**Verified**
- `./mvnw test`: 70 tests, 0 failures. New: 13 `EmployeeManagementIntegrationTest`: invite + accept + login, CUSTOMER role and
  duplicate email rejected, same email allowed in another organization, MANAGER read-only, TECHNICIAN and SUPER_ADMIN 403,
  list only shows own organization + filters + sort whitelist, **another organization's user is 404 for get/update/disable and
  unchanged in the DB**, update + stale version 409, no own-role change, disable revokes refresh + blocks login until enable,
  no self-disable, last active ADMIN protected, resend invalidates the old link.
- Bug found by the tests: login updates `lastLoginAt`, which bumps `@Version`; tests now read the real version.

**Pending**
- Invitation emails (Spring Mail); frontend screens; login rate limiting; refresh-token cleanup job.

## 2026-11-25: Milestone 5, customers and customer logins (backend)

**Done**
- `V5__create_customers.sql`: `customers` (tenant-owned, `UNIQUE (tenant_id, id)`), `customer_users` link with composite
  FKs to customers and users.
- `customer` module: `Customer`, `CustomerUser`, tenant-scoped repositories (bare `Repository`), `CustomerService`,
  `CustomerController` (`/api/v1/customers`, ADMIN + MANAGER per D-027), `CustomerPortalController` (`/api/v1/portal/customer`).
- `user` module public API for other modules: `CustomerLoginService` (`MANDATORY` propagation, CUSTOMER role only) and the
  read-only `LoginAccount` record.
- Name search escapes `%` and `_` (`like ... escape '\'`).

**Verified**
- `./mvnw test`: 81 tests, 0 failures. New: 11 `CustomerManagementIntegrationTest`: create/list/search/filter/sort whitelist,
  field validation errors, TECHNICIAN and CUSTOMER 403, optimistic locking, **another organization's customer is 404 for
  get/update/deactivate/logins and unchanged in the DB**, raw-SQL cross-tenant link rejected by the composite FK, invite +
  accept + login + portal shows only own customer, login of customer A unreachable through customer B (and employees
  unreachable as customer logins), duplicate email 409 with no half-created link, disable/enable login, deactivating a
  customer locks out active and invited logins and activation doesn't re-enable them.
- Fixes found while testing: `CHAR(2)` vs Hibernate's expected `VARCHAR` failed schema validation (column is now `VARCHAR(2)`
  + CHECK); the "literal %" test first failed because MockMvc re-encoded `%25`, and searching "50%" couldn't tell escaped
  from unescaped anyway, so it now searches "%" alone (unescaped, that would match every customer).

**Pending**
- Customer self-service edits (later, with the portal UI); invitation emails; frontend screens.

## 2026-11-25: Milestone 6, assets (backend)

**Done**
- `V6__create_assets.sql`: `assets` with composite FK to customers, partial unique index on `(tenant_id, lower(serial_number))`,
  warranty-after-install CHECK, `UNIQUE (tenant_id, id)`.
- `asset` module: `Asset`, `AssetRepository` (bare `Repository`), `AssetService`, `AssetController` (`/api/v1/assets`),
  `AssetPortalController` (`/api/v1/portal/assets`).
- `customer` module public read API: `CustomerDirectory` + `CustomerRef`.
- `common/web/LikePatterns` (shared escaped "contains" search; customer search refactored onto it).

**Verified**
- `./mvnw test`: 93 tests, 0 failures. New: 12 `AssetIntegrationTest`: register/list/filter/search/sort whitelist, serial
  unique per organization (case-insensitive) but allowed in another organization, date + required-field validation,
  TECHNICIAN 403, move to another customer + stale version 409, retire/reactivate + status filter, no assets for inactive
  customers, **foreign customer id in the body is 404 with nothing created, another organization's asset is 404 for
  get/update/retire and unchanged in the DB, moving an asset to a foreign customer is 404, raw-SQL cross-tenant asset rejected
  by `fk_assets_customer`**, portal shows only the caller's own customer's assets (same-organization other customer 404).
- Bug found by the tests: `lower(:category)` with a NULL parameter fails in PostgreSQL (`lower(bytea)`); the service now
  lower-cases the filter in Java.

**Pending**
- Asset photos/documents (needs file storage), warranty-expiry reminders (notifications milestone), frontend screens.

## 2026-11-25: Milestone 7, service requests (backend)

**Done**
- `V7__create_service_requests.sql`: `tenant_counters`; `service_requests` with four composite FKs, state CHECKs, queue and
  portal indexes.
- `common/persistence/TenantCounters` (atomic upsert numbering, `MANDATORY`).
- `asset` public read API: `AssetDirectory` + `AssetRef`.
- `servicerequest` module: entity with the state machine, tenant-scoped repository, service, staff controller
  (`/api/v1/service-requests`) and portal controller (`/api/v1/portal/service-requests`).

**Verified**
- `./mvnw test`: 104 tests, 0 failures. New: 11 `ServiceRequestIntegrationTest`: per-organization numbering (SR-000001 in
  both CoolAir and LiftCo), only own active assets (other customer's / organization's asset 404, retired 422) and failed
  attempts don't consume numbers, customers see and cancel only their own requests, cancel only while SUBMITTED, review queue
  (status filter, newest first, search by reference and title), approve with priority change, double approve 422, reject
  needs a reason that the customer sees, stale version 409, staff phone-in logging incl. cross-customer/cross-tenant 404,
  role checks, **LiftCo can't list/get/approve/reject CoolAir's request and it stays SUBMITTED**, DB rejects a cross-tenant
  asset and a rejection without reason, **8 parallel requests get exactly SR-000001..SR-000008**.
- All passed on the first run after fixing two compile errors in the test itself (a helper named `post` hid the static
  import; a parameter named `org` hid the `org.springframework` package).

**Pending**
- Email notifications on approve/reject; attachments (photos of the fault); frontend screens.

## 2026-11-25: Milestone 8, work orders (backend)

**Done**
- `V8__create_work_orders.sql`: `work_orders` (composite FKs, one-per-request partial unique index, state CHECKs) and
  `work_order_assignments` (composite FKs to job, technician and assigner; one row per technician per job).
- Public read APIs used: `EmployeeDirectory` (new, user module), `CustomerDirectory.contact` (new), `AssetRef` now carries
  model/serial/location, `ServiceRequestDirectory` (new).
- `workorder` module: `WorkOrder` aggregate + `WorkOrderAssignment`, `WorkOrderRepository` (tenant-scoped, `findForUpdate`
  row lock), `WorkOrderService` (staff), `TechnicianWorkService`, `PortalWorkOrderService`, three controllers.
- `common/web/References` (parse "WO-000001" / "SR-42" / "42"; service request search refactored onto it).

**Verified**
- `./mvnw test`: 115 tests, 0 failures. New: 11 `WorkOrderIntegrationTest`: convert approved request (copied fields, WO
  numbering, two technicians PENDING), second conversion 409, SUBMITTED request 422, other organization's request 404;
  technician checks (other-org technician 404, manager 422, customer login 404, other customer's asset 404) with no numbers
  used up; full technician flow (must accept before start, decline hides the job, can't decline after start, complete needs
  IN_PROGRESS, notes and decline reason visible to the manager, customer portal shows progress and accepted technician);
  add/remove/re-add technicians, last accepted technician of a running job can't be removed; cancelled job frozen; role
  separation; **LiftCo can't list/get/assign/cancel and its technician can't accept CoolAir's job, nothing changed in the DB**;
  customer can't see another customer's job; DB rejects an assignment to another organization's user; **two technicians
  starting at the same moment: exactly one 200 and one 422**.
- One test was wrong, not the code: it re-sent `version: 0` after a cancel had bumped it to 1 and got `409` (correct); fixed
  the test to send the current version so it checks the "already cancelled" rule.

**Pending**
- Scheduling (Milestone 9), parts used (10), notifications to technicians (12), frontend screens.

## 2026-11-25: Milestone 9, scheduling (backend)

**Done**
- `V9__scheduling.sql`: `btree_gist`, `work_orders.scheduled_start/end`, `work_order_assignments.busy_start/end`, CHECKs, exclusion
  constraint `ex_wo_assignments_no_double_booking`, calendar index.
- `WorkOrder.schedule/unschedule` + `syncBlockedTime` (called after assign/unassign/decline/cancel/complete/schedule).
- `SchedulingGuard` (friendly pre-check, query with flush mode COMMIT), `AssignmentRepository`, `ScheduleService`,
  `ScheduleController` (schedule, unschedule, calendar, available technicians, technician calendar).
- `EmployeeDirectory.activeTechnicians`. Schedule fields added to staff, technician and portal views.

**Verified**
- `./mvnw test`: 125 tests, 0 failures. New: 9 `SchedulingIntegrationTest` (offset input stored as UTC, visible to technician
  and calendar; overlap refused with a clear message, back-to-back allowed, assigning into a clash refused; decline and cancel
  free time; available technicians; validation of window length/order, stale version, finished job; unschedule clears all
  blocked time; **organizations don't see or block each other**; DB rejects overlapping rows directly; **two managers booking
  the same technician at once: one 200, one 409**, and the log shows the exclusion constraint did the rejecting) + 1 regression
  test in `ServiceRequestIntegrationTest`.
- **Real bug found**: creating a work order without an asset returned 500 (`Map.of().get(null)` NPE in the response mapping).
  Milestone 8 tests always used an asset, so it slipped through. Service request lists with only asset-less requests had the
  same bug. Fixed at the source (directories return `Collections.emptyMap()`) plus a null guard.

**Pending**
- Working hours, technician leave and travel buffers; recurring maintenance schedules; frontend calendar.

## 2026-11-25: Milestone 10, inventory (backend)

**Done**
- `V10__create_inventory.sql`: `inventory_items`, `warehouses` (incl. vans), `stock_levels` (`CHECK quantity >= 0`),
  append-only `stock_movements` (type/sign/link CHECKs, trigger refusing UPDATE/DELETE).
- `inventory` module: entities, tenant-scoped repositories, `StockLedger` (the only writer of stock: atomic conditional UPDATE /
  upsert + ledger row, MANDATORY transaction), `InventoryService` (catalog, warehouses, receipts, adjustments, transfers in a
  fixed row order, stock list with low-stock filter, movement history), `TechnicianPartsService` (use/return parts on own
  running job), `InventoryController`, `TechnicianPartsController`.
- `workorder` public API: `WorkOrderDirectory` + `WorkOrderRef` (lock the job for parts use, technician visibility rule).
- Decisions D-035, D-036; API section 12; DATABASE_DESIGN 3.11; learning notes milestone-10.

**Verified**
- `./mvnw test`: 133 tests, 0 failures. New: 8 `InventoryIntegrationTest` (catalog/warehouse rules incl. case-insensitive SKU,
  validation, stale version, technician read-only; receive/transfer/adjust with balances, readable "not enough stock" message,
  low-stock filter, ledger sum equals stock; **8 parallel deductions on stock 5: exactly 5 succeed, 3 get 422, final 0**; UPDATE
  and DELETE on the ledger rejected by the trigger, negative stock rejected by the CHECK; technician uses and returns parts,
  can't return more than used, job cost total, parts frozen after completion; only the accepted technician on a running job
  with active items; warehouse with stock can't be deactivated; **cross-organization ids are 404 in every endpoint**).
- The deadlock-avoidance order for opposite transfers is by design and documented; there is no dedicated concurrency test
  for it yet.

**Pending**
- Purchase orders/suppliers, serial tracking, stock valuation, reservations for scheduled jobs; frontend screens.

## 2026-11-25: Milestone 11, billing (backend)

**Done**
- `V11__create_billing.sql`: `invoices` (money and status CHECKs, number only when issued, one live invoice per job),
  `invoice_lines` (price snapshot), append-only `invoice_payments`.
- `billing` module: `Invoice` aggregate (draft edit, issue, payment, void; totals from lines), `InvoiceLine`, `Money` (rounding
  rules), `InvoicePayment`, repositories (incl. `findForUpdate`), `InvoiceService`, `PortalInvoiceService`, controllers.
- Public APIs used: `PartsDirectory` (new, inventory: net parts on a job, item id checks), `WorkOrderDirectory.findAll` (new),
  `CustomerDirectory`, `TenantCounters` ("INVOICE").
- Decisions D-037 to D-039; API section 13; DATABASE_DESIGN 3.12; learning notes milestone-11.

**Verified**
- `./mvnw test`: 143 tests, 0 failures. New: 10 `BillingIntegrationTest` (invoice from a completed job copies parts and keeps
  the price after a catalog change, one live invoice per job, unfinished job refused, technicians forbidden; per-line rounding
  incl. 0.009 → 0.01 and validation of currency, money decimals, PART without item; numbers only on issue and gap-free even
  after a failed issue, issued invoices final, stale version, bad dates, search by number; partial payments, overpayment
  message, PAID, no void with payments, negative/future payments; **two parallel 600 payments on 1000: one 201, one 422**;
  void keeps the number and frees the job, replacement gets the next number; database refuses edits of payments and money
  states that don't add up; portal shows only own non-draft invoices without internal fields; overdue filter;
  **cross-organization ids are 404 everywhere**).
- Bug found while testing: a nullable `LocalDate` parameter in `(:p is null or ...)` failed in PostgreSQL ("could not
  determine data type of parameter"), the same family as the M6 `lower(bytea)` bug. Replaced with a boolean flag plus an
  always-set date.

**Pending**
- Credit notes, refunds/payment reversals, discounts, split taxes (CGST/SGST/IGST), PDF invoices, online payments,
  overdue by organization time zone; frontend screens.

## 2026-11-25: Milestone 12, notifications (backend)

**Done**
- `V12__create_notifications.sql`: `notifications`, `email_outbox`.
- Events published by workorder (assigned, scheduled, completed), servicerequest (reviewed), billing (invoice issued) and
  inventory (`StockLedger` publishes `LowStockEvent` when a deduction crosses the reorder level).
- `notification` module: `NotificationListeners` (same-transaction), `NotificationService` (MANDATORY), entities and
  repositories, `NotificationController`, `EmailOutboxController` (ADMIN), `EmailDispatcher` (scheduled worker, SKIP LOCKED,
  backoff, dead letter), `MailConfig` (log/smtp senders chosen by `OPSPILOT_MAIL_MODE`).
- Public APIs: `ContactDirectory` (user module, ACTIVE users only), `CustomerDirectory.loginUserIds`.
- Dependency `spring-boot-starter-mail`. `.env.example` documents the new variables (no values).
- Decisions D-040 to D-042; API section 14; DATABASE_DESIGN 3.13; learning notes milestone-12.

**Verified**
- `./mvnw test`: 149 tests, 0 failures. New: 6 `NotificationIntegrationTest` (technicians get assignment + schedule
  notifications, unread count, read/read-all, someone else's notification 404; customer logins get approved/completed/
  invoice notifications with exact text and emails queued, another customer's login gets nothing, internal completion notes
  not copied; low stock alerts admin + manager exactly once per crossing, technicians nothing; **a rolled-back transaction
  leaves no notification or email** and a committed one does; retries with backoff until FAILED after 5 attempts, admin
  dead-letter list without bodies, manager 403, other organization sees nothing, next email SENT with `sent_via=LOG`;
  **two parallel workers over 30 emails send each exactly once**).
- Emails in tests go to a fake sender; in local mode they are only logged. No real email was sent.
- The scheduled trigger (`@Scheduled`) is disabled in tests; tests call `dispatchDue()` directly. Checked separately with
  `./mvnw spring-boot:run` against the Compose database (interval 3 s): Flyway applied up to v12, the app started, the
  worker's `FOR UPDATE SKIP LOCKED` query ran 4 times in ~12 s with no WARN/ERROR lines, health UP.

**Pending**
- Invitation emails (D-041), per-user preferences, push/SMS, frontend bell.

## 2026-11-25: Milestone 13, reporting (backend)

**Done**
- `reporting` module: `ReportService` (plain SQL via JdbcTemplate, tenant-scoped, read-only), `ReportController`,
  `ReportViews`. Five reports: operations, technicians, revenue, receivables aging, inventory. No migration needed (existing
  indexes cover the filters at this size).
- Decision D-043; API section 15; learning notes milestone-13.

**Verified**
- `./mvnw test`: 155 tests, 0 failures. New: 6 `ReportingIntegrationTest`. Durations are set to known values with SQL after
  the API created the rows; bucket dates are relative to today in Asia/Kolkata, so the expectations don't depend on the run
  date. Checked exact values: review 2.0 h, on-site 3.0 h average, created→completed 10.0 h, counts by status; technician
  rows (completed, declined, active) and that an inactive-in-period technician is left out; **a job completed 20:00 UTC on
  25 Nov counts for 26 Nov in Kolkata**; revenue per currency and month incl. a VOID and a draft excluded and a payment
  counted in the month it arrived; aging buckets 100/200/180/400/500 with a fully paid invoice excluded; stock value per
  warehouse incl. fractional quantities and net parts used; range validation and roles; **another organization sees only
  zeros/empty lists in every report**.

**Pending**
- CSV export, caching for large tenants, charts in the frontend.

## 2026-11-26: Milestone 14, hardening (backend)

**Done**
- `V13__create_login_throttle.sql`; `LoginThrottle` (check, record failure/success in `REQUIRES_NEW`, hourly cleanup),
  wired into tenant and platform login; `TooManyRequestsException` → `429` + `Retry-After`; `ErrorCode.TOO_MANY_REQUESTS`.
- `POST /api/v1/email-outbox/{id}/retry` (ADMIN) for dead-lettered emails.
- Decisions D-044 (throttle) and D-045 (why no Redis/Kafka yet, and the conditions to add them). API, DATABASE_DESIGN 3.14,
  learning notes milestone-14.

**Verified**
- `./mvnw test`: 159 tests, 0 failures. New: 4 `LoginThrottleIntegrationTest` (5 failures → 429 with `Retry-After: 900` even
  for the right password, letter case doesn't reset it, a colleague is unaffected; lock expiry; success resets the count;
  unknown accounts, unknown organizations and platform logins lock the same way, no `@` stored) + retry flow in
  `NotificationIntegrationTest` (other organization 404, manager 403, FAILED → PENDING → SENT, retry on SENT 422).
- First run failed honestly: `Retry-After` came out as 899 because seconds were truncated. Now rounded up, so clients never
  retry too early.

**Pending**
- Per-IP limits (needs the trusted proxy header from the deployment), CAPTCHA after lockouts, admin "unlock" action.

## 2026-11-26: Milestone 15, CI, containers, observability

**Done**
- Micrometer Prometheus registry; `/actuator/prometheus` only on the management port (`ManagementPort` + `SecurityConfig`),
  `/livez` `/readyz` on the API port. Business counters for logins, emails, issued invoices, low-stock alerts (D-046, D-047).
- `application-prod.yml` (management port 8081, ECS JSON logs, no stack traces, graceful shutdown) (D-048).
- `backend/Dockerfile` (multi-stage, layered, non-root, healthcheck) + `.dockerignore`.
- Compose profiles `app` and `observability` with `infrastructure/observability/` (Prometheus scrape config, Grafana
  datasource provisioning); `.env.example` gains `GRAFANA_ADMIN_PASSWORD`, `BACKEND_PORT` (D-049).
- `.github/workflows/ci.yml` (D-050), not pushed: the repository has no remote.

**Verified**
- `./mvnw verify`: 160 tests, 0 failures. New `ObservabilityIntegrationTest` (real servers on random API + management
  ports: scrape 200 with `opspilot_logins_total{result="failure"}`, no email/org code in the output; API port 401 for the
  scrape path, `/readyz` `/livez` 200).
- Frontend `npm run lint` and `npm run build` pass.
- Containers: backend image ran with the `prod` profile against Compose PostgreSQL. Docker health `healthy`, `/readyz` 200,
  public `/actuator/prometheus` 401, port 8081 not reachable from the host, process runs as uid 100 (`opspilot`), logs are
  JSON. Prometheus target scraped `opspilot_logins_total` after a failed login; Grafana started with the provisioned
  Prometheus datasource and rejected `admin/admin`.
- **Not verified here:** the full multi-stage `docker build` (stage 1's Maven download can't pass this sandbox's TLS
  proxy; the runtime stage was built from the host jar instead) and the workflow on GitHub (no remote). Both are expected
  to run in CI.
- First tries failed honestly: `/actuator/health` was 404 on the API port with a separate management port (→ probe
  aliases); `:?` in a profiled compose service broke the DB-only `up` (→ `:-` + Grafana entrypoint guard).

**Pending**
- Image registry + deploy (Milestone 16, ask first), alert rules, a Grafana dashboard JSON, tracing.

## 2026-11-26: Milestone 16, AWS infrastructure as code (not applied)

**Done**
- `infrastructure/terraform/`: VPC (2 AZs, public + private subnets, no NAT), security groups (internet → ALB → 8080 →
  tasks → 5432 → RDS), ECR (immutable tags, scan on push, keep 20), RDS PostgreSQL 17 (private, encrypted, TLS forced,
  backups, deletion protection, RDS-managed password), Secrets Manager JWT secret (value set by hand), ECS Fargate
  service (rolling deploy, circuit breaker, CloudWatch logs, Container Insights), ALB (`/readyz` health check, optional
  HTTPS with redirect), least-privilege IAM roles. `RUNBOOK.md` (deploy, update, tear down, cost drivers).
- `tests/plan.tftest.hcl` (mocked AWS provider) and a `terraform` CI job. Decisions D-051 to D-053, learning notes.

**Verified**
- Terraform 1.9.8 with AWS provider 5.80.0 (official release zips, SHA-256 checked; the Terraform registry is blocked in
  this sandbox, so a local filesystem mirror was used): `fmt -check` clean, `validate` passes, `terraform test` 5 passed.
  Changing the app ingress port to 8081 makes a test fail (checked, then reverted).
- **Not verified:** any real `plan` or `apply` (no AWS account or credentials used; nothing was created and nothing cost
  money). AWS-side rules that mocks can't know (engine version, instance class availability) are unproven until then.

**Pending (needs your go-ahead)**
- Real deployment: AWS account, budget alert, domain + ACM certificate, `terraform apply`, image push.
- Image publishing from CI with GitHub OIDC (no long-lived AWS keys), frontend hosting (S3 + CloudFront), separate DB
  users for app and Flyway, private subnets + NAT/VPC endpoints for prod, alerts.

## 2026-11-26: Milestone 17, frontend login and app shell

**Done**
- Session layer (`shared/auth`, `shared/api`): token in memory, single-flight refresh, one retry on 401, session end
  clears the cache; problem-details parsing.
- Login page (organization + platform), invitation page (`#token=`), `AppLayout` (role menu, responsive, bell),
  route guards, dashboard, notifications list (unread filter, mark read / all read, follow internal links).
- Vitest + Testing Library (14 tests); `npm test` added to CI. Decisions D-054, D-055. Removed the Milestone 0
  placeholder pages (Home/About/RootLayout); the backend status card moved to the platform overview.

**Verified**
- `tsc -b`, `oxlint`, `vitest` (14 passed; removing single-flight makes the parallel-refresh test fail).
- Browser (Playwright/Chromium, local backend + Compose PostgreSQL, test organizations created through the platform API):
  anonymous → login; invitation accepted, token removed from the URL, reused link rejected; wrong password message; login
  → `/app`; reload keeps the session with exactly one refresh call and empty web storage; cookie `HttpOnly`,
  `SameSite=Strict`, path `/api/v1/auth`; admin opening `/platform` lands on `/app`; logout + reload stays logged out;
  platform admin → `/platform`; iPhone 13 viewport menu opens without horizontal scroll; a real low-stock event shows
  in the bell and dashboard, clicking it marks it read (server count 0).
- First tries failed honestly: notification links pointed outside `/app` (fixed with the prefix + in-layout "not
  available yet" page); two test-script mistakes (hash-only navigation, ambiguous link name).

**Pending**
- Screens per role (employees, customers, assets, service requests, work orders, scheduling, technician app, portal,
  inventory, billing, reports).

## 2026-11-26: Milestone 18 (part 1), backend gaps closed

**Done**
- Concurrency test for opposite stock transfers (`InventoryIntegrationTest.oppositeTransfersAtTheSameTimeDoNotDeadlock`).
- `RefreshTokenCleanup` (nightly, whole expired families only) + `RefreshTokenCleanupTest` (D-056).
- Invitation emails: `V14__invitation_emails.sql` (`kind`, `CANCELLED`), `InvitationIssuedEvent`,
  `InvitationEmailListener`, token created at send time in `EmailDispatcher` (D-057). D-041 updated.
- Frontend tour: screenshots of every current screen with a demo organization created through the API
  (`/mnt/project-files/screenshots/frontend-tour-2026-11-26/`).

**Verified**
- `./mvnw verify`: 164 tests, 0 failures. Opposite transfers: 40 parallel, all 201, totals unchanged. Invitation email:
  stored body keeps the placeholder and no admin token; the emailed token differs from the admin's and is not stored in
  plain text; emailed link activates the account, admin's copy then `400 INVITATION_INVALID`; already-accepted invitation
  → email CANCELLED, not sent.
- One existing assertion changed honestly: a customer now also receives an invitation email, so the "3 emails" check
  counts only `kind = 'PLAIN'`.

**Still open (backend)**
- Per-IP rate limits (with the real load balancer), and the business features listed as later in earlier milestones.

## 2026-11-26: Milestone 18 (part 2), employee and customer screens

**Done**
- Employees (`/app/employees`): filters, invite (shows one-time link + email queued), manage dialog (edit, disable/enable,
  new invitation), manager read-only, own role/disable locked.
- Customers (`/app/customers`, `/app/customers/:id`): debounced search, type/status filters, create/edit form (empty →
  null for full PUT), activate/deactivate, portal logins (invite, new link, disable/enable).
- Shared UI: `Dialog` (native `<dialog>`), `StatusBadge`, `Pager`, `SelectField`, `InvitationLinkBox`; `useHasRole`;
  `actionErrorMessage` (409 stale version, 403, 404, field errors, 409/422 server text).
- Tests: 18 frontend tests (new: manager read-only, invite shows link, 422 rule shown, search sends one request).

**Verified**
- `tsc`, `oxlint`, `vitest` 18 passed. Backend restarted with V14 applied.
- Browser (Playwright, demo organization): invite employee shows link; duplicate email shows the 409 text; own role
  locked and no self-disable; disable then enable Tara; edit Ravi; create customer (client-side email validation first);
  invite portal login; edit notes; search "sun" hides other customers; manager sees no invite/manage buttons; technician
  redirected from `/app/customers` with no menu entry; phone views without horizontal scroll. Two invitation emails went
  through the outbox in log mode, both SENT, stored bodies without any token.

## 2026-11-26: Milestone 19, service requests, work orders and scheduling screens

**Done**
- Backend: login/`/me` now include `tenant.timeZone` (one field on `UserSummary.TenantSummary`; test added).
- Service requests (`/app/service-requests`, `/:id`): filters + search, log a request for a customer (phone call),
  approve with priority, reject with reason, cancel, create the work order with technicians (409 "already exists").
- Work orders (`/app/work-orders`, `/:id`): filters + search, "New job" without a request, edit, cancel with reason,
  add/remove technicians with free/busy hints for the visit time, schedule/reschedule/remove time in the organization's
  time zone (D-058).
- Schedule (`/app/schedule`): week board, technicians × days, previous/this/next week (D-059).
- Shared: `shared/time.ts`, `useTimeZone`, `useDebounced`, `SearchBox`, pickers (`CustomerPicker`, `AssetSelect`,
  `TechnicianChecklist`), more badge colours. Test helper: organization with a time zone; jsdom `<dialog>` polyfill.

**Verified**
- `./mvnw verify`: 164 tests, 0 failures. `tsc`, `oxlint` clean; `vitest` 25 passed (new: time conversion, schedule
  sends UTC for 10:00 India time with the version, 404 message, week board request range and cell placement).
- Browser (Playwright, demo organization, manager Ravi): logged a request, approved, converted with Tara, scheduled
  tomorrow 10:00-12:00 (shown as 10:00 AM-12:00 PM Asia/Kolkata); two tabs editing the same job → second save shows the
  "someone else changed this" message; created a planned job for 11:00-13:00, Tara shown "busy", assigning her anyway
  → backend refuses "already booked on WO-000001"; week board shows both visits on Friday; phone list readable;
  technician typing `/app/work-orders` is sent to the dashboard.

**Next**
- Technician app, customer portal, assets, inventory, billing, reports, platform tenants screens.

## 2026-11-26: Milestone 20, technician app

**Done**
- `/app/technician/jobs` (To do / In progress / Done tabs, "Needs your answer"), `/app/technician/jobs/:id` (when, customer
  with call and map links, equipment, teammates; Accept / Decline with reason / Start / Complete with notes; parts used,
  add from a store or van, return), `/app/technician/schedule` (next 14 days by day). Routes match the links the backend
  already puts in notifications. Technician dashboard shows jobs waiting for an answer and today's visits (D-060).
- Shared inventory API module (`features/inventory/api`) for this and the inventory screens.
- Backend: the "job scheduled" notification now states the time in the organization's zone instead of raw UTC
  (`NotificationListeners`, test asserts "1 Dec 2026, 15:30-17:30 (Asia/Kolkata)" for 10:00Z).

**Verified**
- `NotificationIntegrationTest` 8/8; `tsc`, `oxlint` clean; `vitest` 28 passed (new: accept call, `tel:` link, time in org
  zone, parts dialog offers only active stores and items in stock and sends the chosen amount, 404 message).
- Browser (iPhone 13 profile, Tara): accept → start → add 9 filters refused "Not enough stock: 4 available, 9 requested" →
  add 2 → parts value 701.00 → complete with notes; dashboard shows today's 16:00-17:30 visit and "1 new job needs your
  answer"; manager opening `/app/technician/jobs` is sent to the dashboard.

## 2026-11-26: Milestone 21, customer portal

**Done**
- `/app/portal/requests` (+ `/new`, `/:id` with cancel while waiting), `/app/portal/work-orders` (+ `/:id`, what was
  done, technician names), `/app/portal/equipment` (warranty state), `/app/portal/invoices` (+ `/:id`, lines, payments,
  still to pay, overdue). Routes match the links in customer notifications (D-061).
- Shared: invoice schemas and `InvoiceLines` (cards on phones, table on wider screens, totals always visible),
  `formatMoney`.

**Verified**
- `tsc`, `oxlint` clean; `vitest` 30 passed (new: portal request sends no customer id and hides retired equipment;
  invoice detail shows server totals and balance).
- Browser (iPhone 13, Meera of Hotel Lakeview; demo data: 2 assets and INV-000001 for WO-000001 created through the
  API as the manager): equipment with warranty dates; request sent for the ice machine and it appears in the office
  list for Ravi; completed visit shows the technician's notes; invoice total 2,597.18 (701.00 + 1,500.00 + 18% tax
  396.18), 1,000.00 paid by UPI, 1,597.18 still to pay; customer typing `/app/customers` is sent home.

## 2026-11-26: Milestone 22, equipment screens

**Done**
- `/app/assets` (search name/model/serial, in use/retired filter, add), `/app/assets/:id` (details, warranty state,
  edit incl. moving to another customer, retire / put back in use). The same list sits on each customer's page with
  the customer fixed. Form blocks a warranty ending before installation and sends empty fields as `null` (full PUT).

**Verified**
- `tsc`, `oxlint` clean; `vitest` 31 passed (new: asset form date rule and nulls).
- Browser (Ravi): add "Lobby AC 2" with serial `dk-50-0001` → backend `409` "already exists" shown (case-insensitive
  match with DK-50-0001); with a new serial → created; retire → notice shown and it disappears from the customer's
  in-use list.

## 2026-11-26: Milestone 23, inventory screens (+ one backend fix)

**Done**
- `/app/inventory/stock` (filter by store/van, item, low stock; Receive, Transfer, Adjust dialogs), `/items` (search,
  new, edit price/reorder level/status), `/warehouses` (stores and vans, new, edit), `/movements` (ledger with filters).
  `?itemId=` opens the stock list filtered, which is where the low-stock notification points.
- **Backend bug found by the browser check:** receipts, adjustments and transfers answered with `"id": null` for the
  ledger rows they had just written (the id was generated inside `StockLedger.apply` and thrown away). `apply` now
  returns the row's id with the balance; `InventoryIntegrationTest` asserts the id is present.
- Frontend: an error that is not an HTTP failure (bug, response not matching its schema) now says "Something went
  wrong on this screen" and is logged, instead of the misleading "Cannot reach the server" (that's how the bug above
  first looked).

**Verified**
- `InventoryIntegrationTest` 9/9; `tsc`, `oxlint` clean; `vitest` 34 passed (new: stock list honours `?itemId=`; transfer
  needs two different places and a positive amount; network vs client error message).
- Browser (Ravi): low-stock notification opens the filtered stock list; receive 10 filters with a note; transfer 50 kg
  from a van holding 3 refused "Not enough stock: 3 available, 50 requested"; duplicate SKU `flt-200` refused; new item
  created; ledger shows receipts, adjustments and the part used on WO-000001. (The demo ledger has several identical
  "PO 4411" receipts: the check script was re-run while being fixed. One adjustment says so in its reason.)

## 2026-11-26: Milestone 24, billing screens

**Done**
- `/app/invoices` (search by number, status, only overdue; new draft from a finished job with a parts tax rate, or
  blank for a customer) and `/app/invoices/:id` (draft line editor for labour/parts/other with item picker, currency,
  notes; issue with dates; record payment with balance prefilled; void with reason; payments list) (D-062).

**Verified**
- `tsc`, `oxlint` clean; `vitest` 36 passed (new: draft save sends numbers and no totals; payment over the balance shows
  the server's message).
- Browser (Priya): second invoice for WO-000001 refused "already has an invoice"; blank draft with 1 × 4,500.00 labour +
  1.5 × 420.00 part at 18% → server total 6,053.40 (5,130.00 + 923.40); issued as INV-000002; paying 999,999 refused
  "more than the balance due 6053.40"; 2,000.00 by bank transfer recorded; Void no longer offered.

## 2026-11-26: Milestone 25, reports

**Done**
- `/app/reports`: period (this month, last 30 days, this year, custom), operations, revenue by month, money owed today
  with ageing buckets, technicians, inventory value and most used parts. Office dashboard shows four of these numbers
  for this month with links. Every figure is the reports API's (D-043); averages with nothing to average show "–",
  not 0.

**Verified**
- `tsc`, `oxlint` clean; `vitest` 37 passed (new: "this month" asked for in the organization's zone at 01:30 IST on the
  26th while it is still the 25th in UTC; averages formatted; empty revenue message).
- Browser (Priya): dashboard numbers and reports page render with no errors; demo figures match what was created
  today (2 invoices 8,650.58 incl. 1,319.58 tax; 3,000.00 collected; 5,650.58 outstanding, not yet due); custom period
  with From after To is caught before any request. Times on site show "under 1 min" for the demo jobs that were
  started and completed seconds apart.

## 2026-11-26: Milestone 26, platform organizations screens

**Done**
- `/platform` lists organizations (status filter) with the backend status card; "New organization" registers code,
  name, time zone (browser's list of IANA zones), contacts and first admin, then shows the admin's one-time setup link;
  `/platform/tenants/:id` shows details with Suspend (confirmation) / Reactivate. Platform staff still see nothing inside
  an organization (D-023).

**Verified**
- `tsc`, `oxlint` clean; `vitest` 38 passed (new: register sends lower-cased code and nulls for empty contacts; link shown).
- Browser (root@opspilot.test): code `demo` refused as taken; "Frostline HVAC" created with Neha Iyer's link; suspended
  Demo Cooling Services → Ravi's sign-in refused with the usual neutral message (no hint that the organization exists);
  reactivated → Ravi signs in again.

With this, every backend feature has a screen. The frontend checklist from Milestone 17 is complete.

**Full check after Milestones 19-26 (2026-11-26):** `./mvnw verify` 164 tests, 0 failures (the backend changes of this
run: tenant time zone in the session user, notification time text, ledger ids in stock-change responses; each covered
by an assertion in an existing test). Frontend: `tsc`, `oxlint` clean, `vitest` 38 passed.

## 2026-11-27: Milestone 27, demo data script and browser tests

**Why:** after the localhost walkthrough, a fresh laptop starts with an empty database and the only way to see the app
was to create everything by hand. The browser checks of Milestones 17-26 lived outside the repo.

**Done**
- `scripts/seed-demo.mjs`: one command fills a local backend with a small fake company and a full job story (D-063).
  `.env.example` gains `OPSPILOT_DEMO_PASSWORD`.
- `frontend/e2e` + `playwright.config.ts` + `npm run e2e`: 5 browser tests across all roles on a fresh organization per
  run (D-064). Vitest now only picks up `src/**/*.test.ts(x)`; `tsconfig.node.json` type-checks the e2e files.

**Verified**
- Seed script on the running backend: organization `seedtest` created with every step; second run stops with
  "already exists"; short demo password and a non-localhost URL are refused before any request.
- `npm run e2e`: 5 passed (about 16 s, Chromium). To check the tests can fail, two expectations were changed on purpose
  ("Paid in full" instead of "Still to pay", office nav visible for a customer): the test failed, then was restored.
- `tsc -b`, `oxlint` clean; `vitest` 38 passed; `vite build` OK. No backend code changed.

## 2026-11-27: Milestone 28, design system and dark mode

**Why:** Sarvesh: "if backend is done lets work on frontend". Every feature had a screen, but in Tailwind's default
grey/blue; the design from the UI thread (docs/UI_DESIGN.md) was never applied.

**Done**
- `src/styles/tokens.css` (light + dark variables) and `@theme inline` in `index.css`; `field` utility for inputs;
  base styles (display font for headings, focus ring, tabular numbers in tables, reduced motion, accent colour).
- Codemod over all screens (about 500 colour classes) to semantic tokens; `Button` variants primary / secondary /
  ghost / danger; `StatusBadge` with a dot and one tone per state; Dialog, Alert, selects on tokens; IDs (WO-, SR-,
  SKU, store codes) in the mono font.
- Theme switch in the top bar (device -> light -> dark), no-flash script in `index.html`. Fonts via `@fontsource`.
- Small fixes seen while checking: "1 open invoices" -> "1 open invoice"; schedule board titles hyphenate instead of
  breaking mid-word; schedule priority stripe colours follow the design (Medium = info, Low = muted).

**Verified**
- Contrast script over the token pairs: all >= 4.5:1 in light and dark after darkening `--fg-3` and the copy button.
- `tsc`, `oxlint` clean; `vitest` 42 passed (new: theme follows the device, explicit choice wins, blocked storage,
  junk value); `vite build` OK; `npm run e2e` 5 passed.
- Browser, both themes: login, dashboard, work orders, work order detail, schedule, stock, invoice, New job dialog,
  technician home on a phone in dark mode.

## 2026-11-27: Milestone 29, layouts per role

**Done**
- `AppLayout` rewritten (D-066): grouped dark sidebar for office/platform, bottom tab bar for technician and customer
  phones, top-bar links for the customer portal on desktop; organization card (name + code) in the sidebar.
- Technician job action bar moved above the tab bar on phones.

**Verified**
- `tsc`, `oxlint` clean; `vitest` 45 passed (new: nav groups per role, tab bars stay at 5 items or fewer and never
  link to office pages, platform sees only organizations); `npm run e2e` 5 passed (the tests find "Main" navigation
  on both the sidebar and the tab bar).
- Browser: office desktop light, office phone with menu open, technician job on a phone (action bar + tabs both
  visible), customer desktop top nav and phone tabs in dark mode, platform sidebar.

## 2026-11-27: Milestone 30, search palette, Create menu, toasts

**Done**
- `features/search`: `CommandPalette` (Ctrl/Cmd+K or the header box) over customers, work orders, service requests,
  equipment, invoices, plus pages and create actions (D-067).
- Header "+ Create" menu (New job, Log a phone request, New invoice, New customer) via `?new=1` (`useCreateParam` in
  the four list pages).
- Toasts: `shared/ui/toast.ts` store + `Toaster`; `meta.success` on 33 mutation hooks (work orders, requests,
  invoices, customers, employees, equipment, inventory, technician job actions and parts).

**Verified**
- `tsc`, `oxlint` clean; `vitest` 49 passed (new: palette opens with Ctrl+K and focuses the box; searches every list
  with q, survives one list failing, keyboard Enter navigates; toast cap and timeout; manual dismiss);
  `npm run e2e` 5 passed.
- Browser: palette results for "lake"; Create -> New invoice opens the invoice dialog (dark); "Changes saved" toast
  after editing a work order; office phone header (search icon, + button, no overflow at 390 px).

## 2026-11-27: Milestone 31, charts, skeletons, empty states

**Done**
- `shared/ui/charts.tsx` (D-068): revenue per month (invoiced vs collected) on Reports and, for the last six months,
  on the office dashboard; receivables by how late and jobs completed per technician as bar lists. Tables moved under
  "Show as table". Chart colour tokens `--chart-1/2` per theme.
- `shared/ui/Skeleton.tsx`: 32 "Loading…" lines replaced by skeleton rows (lists) or a skeleton page (details).
- Empty states: roomier dashed panels. Plurals fixed ("1 invoices").

**Verified**
- Palette validator: light #0A918C/#C26A1B and dark #36B3AA/#D9822F pass all checks (first light petrol #0B6E6E
  failed the chroma floor, so the chart teal is a little brighter than the button colour).
- `tsc`, `oxlint` clean; `vitest` 51 passed (new: chart reads every value as its accessible name, legend for two
  series; bar list prints values and scales to the largest); `npm run e2e` 5 passed.
- Browser: dashboard chart (light), reports with chart, aging bars and table toggle (dark), technician jobs list
  with the API delayed 3 s shows skeleton rows on a phone.

## 2026-11-27: Milestone 32, accessibility pass

**Done**
- `@axe-core/playwright` + `e2e/a11y.spec.ts` (D-069): login, 12 office pages, work order detail, New job dialog and
  search palette in light and dark; technician and customer screens on a phone; keyboard-only test.
- Fixes from the first run (3 of 6 a11y tests failed): `label-content-name-mismatch` and `color-contrast` on the
  search button, `link-in-text-block` on the portal equipment page (now all links inside `<p>` are underlined),
  `scrollable-region-focusable` on 6 table wrappers. Skip link + focusable `<main>`.

**Verified**
- `npm run e2e`: 12 passed (5 role flows + 7 accessibility). `tsc`, `oxlint` clean; `vitest` 51 passed; build OK.
- Not done yet: the production bundle is one 746 KB chunk (217 KB gzip). Splitting it per role with lazy routes is
  the next performance step.

**Frontend polish run (Milestones 28-32) in short:** the design from docs/UI_DESIGN.md is applied everywhere with
light and dark themes, each role has its own layout, the office has Ctrl+K search, a Create menu and confirmation
toasts, reports have charts, and accessibility is tested on every run.


## 2026-11-27: Milestone 33, code splitting

**Done**
- `src/app/lazyPage.ts` + `router.tsx`: every feature page is a lazy route (D-070). `<Suspense>` with the skeleton
  page inside `AppLayout`; office snapshot and technician-today widgets on the dashboard are lazy too.
- `playwright.config.ts`: `E2E_PREVIEW=1` (or `npm run e2e:prod`) builds and serves the production bundle and runs
  the same tests against it.

**Verified**
- `vite build`: first chunk 746.30 KB / 217.30 KB gzip before, 324.56 KB / 103.35 KB gzip after (-53% gzip).
- `tsc`, `oxlint` clean; `vitest` 51 passed; `npm run e2e` 12 passed on the dev server and 12 passed on the
  production build (`npm run e2e:prod`).

## 2026-11-27: Milestone 34, suppliers and purchase orders

**Done**
- V15: `suppliers`, `purchase_orders` (PO-000001 per organization), `purchase_order_lines`, and
  `stock_movements.purchase_order_id`. Backend in the inventory module (D-071): draft, order, cancel, receive in parts,
  reorder suggestions. API section 12a.
- Screens under Inventory: Reorder (pick low items, create a draft PO with the suggested quantity and last cost),
  Purchase orders (list, detail, edit draft, mark ordered, receive goods, cancel), Suppliers.
- Demo seed adds a supplier and an ordered PO for the capacitor that is below its reorder level.
- Design and animation skills installed in the repo: Impeccable (`.claude/skills/impeccable`) and Emil Kowalski's skills.

**Verified**
- Backend: 169 tests passed (5 new). The new tenant-isolation test caught a real leak on the first run: the reorder
  suggestion query filtered the purchase-order parts by organization but not the items, so another organization saw
  Cool Air's low items. Fixed (`i.tenant_id = ?`) and the test now passes.
- Frontend: `tsc`, `oxlint` clean; `vitest` 53 passed (2 new: receiving can't exceed what is still to come and only
  sends lines that arrived; reorder picks become a draft with suggested quantity and last cost); `npm run e2e` 12 passed
  (accessibility checks now include Reorder, Purchase orders and Suppliers).
- Browser, seeded org: reorder shows the capacitor (2 on hand, 6 on order, suggest 0), receiving 4 on PO-000001 makes it
  "Partially received" and stock goes 2 -> 6.

## 2026-11-27: Milestone 35, homepage, passwords, sign-up, rate limit

**Done**
- Public homepage at `/` (D-075): first a plain version, then redesigned after feedback into a dark launch page
  (glow hero, tilted product shot, bento features, job flow, pilot pricing). Live preview published as an Artifact.
- Forgot password by email link, change password when signed in (D-072). V16 `password_reset_tokens`, email kind
  PASSWORD_RESET in the outbox (token created at send time, only its hash stored, at most one email per 2 minutes).
- Company self-sign-up with its own organization code, live "code available" check, setup link by email only (D-073).
- Per-IP rate limit filter: 20 login-type requests and 600 other API calls per minute, `429` + `Retry-After` (D-074).
- Screens: `/signup`, `/forgot-password`, `/reset-password`, change-password dialog (key icon in the top bar),
  "Forgot password?" and "Create a workspace" links on login.

**Verified**
- Backend: 179 tests passed (10 new: reset link works once and only for that account, old sessions revoked, silent
  for unknown accounts and other organizations, no token in the stored email, resend gap, expired and replaced links,
  change password, sign-up with link by email only, reserved/taken codes, a brand-new organization sees only itself,
  429 with Retry-After per IP, sign-up switched off). The first full run found the rate-limit filter broke a web-slice
  test (no Clock bean there); fixed with a fallback clock.
- Frontend: `tsc`, `oxlint` clean; `vitest` 63 passed (10 new); browser tests now include sign-up from the homepage,
  forgot password, change password, and axe checks of the homepage, sign-up and password pages in light and dark mode.
- Browser tests: 19 passed. One failed at first: the platform list was sorted by name and every test organization has
  the same name, so the newest one fell off page 1. The organization list is now newest first (backend default and the
  screen), which is also what the platform admin wants once companies sign up on their own.

## 2026-11-27: Milestone 36, printable invoice and CSV exports

**Done**
- V17: organization address, GSTIN and invoice footer; customer GSTIN (D-076). `Organization` page under Team
  (admin edits, manager reads). GSTIN field on the customer form and detail page.
- Print page for invoices with A4 print styles, "Print / PDF" button on the office and portal invoice screens; the
  browser saves it as PDF named "<company> <invoice number>". Draft and void watermarks.
- CSV exports for customers, work orders, invoices and stock, with "Export CSV" buttons on those screens (D-077).

**Verified**
- Backend: 183 tests passed (4 new: CSV opens in Excel with BOM and quoting, a formula in a customer name is made
  harmless, exports contain only the caller's organization, technicians can't export, admin-only profile edit with
  version check, the other organization untouched).
- Frontend: `tsc`, `oxlint` clean; `vitest` 66 passed (3 new); browser tests 21 passed (new: admin sets the GSTIN and
  it shows on the printed invoice; customers CSV downloads with the right name and content; Organization page passes
  the accessibility check).

## 2026-11-27: Milestone 37, job photos, files and customer signature

**Done**
- V18 `work_order_attachments`; bytes in `FileStorage` (`LocalFileStorage`, folder from `OPSPILOT_STORAGE_DIR`,
  Docker volume `opspilot-uploads`); type from magic bytes, 10 MB limit, safe download headers (D-078).
- `AttachmentService` holds every rule (office / technician on the job / customer of the job, else 404).
- One attachments panel used on three screens: office job page (photos, PDF files, signature), technician job screen
  (photos shrunk to 1600 px in the browser, signature pad with signer name), customer visit page (photos and
  signature only).
- Known gap written down: AWS Fargate has no persistent disk; S3 storage needed before uploads are used there.

**Verified**
- Backend: 192 tests passed (9 new: photo stored and served with nosniff/inline, other organization / other
  technician / other customer get 404 on list, content, delete and upload, customers never see office files and
  can't upload, HTML renamed .jpg refused and a mislabelled PNG stored as PNG, over 10 MB refused, signature only
  after start and replacing the old one with its file removed, technician delete rules, cancelled job, file name
  cleaning). A real 12 MB upload to the running server returns 413.
- Frontend: `tsc`, `oxlint` clean; `vitest` 71 passed (5 new); browser tests 22 passed (new: Tara adds a photo and
  takes Meera's signature on her phone screen, Ravi attaches a PDF, Meera sees the photo and signature but not the PDF).

## 2026-11-28: Milestone 38, quotes and AMC contracts

**Done**
- V19: quotes with lines, AMC contracts with covered equipment and a visit log (D-079).
- Office: Quotes (draft editor, send, withdraw, approved quote -> job with technicians) and AMC contracts (create,
  edit, cancel, "create next visit now", visit list linking to the jobs). Both under Work in the menu.
- Portal: quotes with Approve / Decline (reason), expired and withdrawn states; contracts with their visits.
  "Invoices and quotes" and "Equipment and contracts" keep the customer's phone tab bar at five items.
- Hourly contract worker creates each visit job 7 days ahead in the organization's date; notifications for sent,
  approved and declined quotes. Demo data: one quote waiting for Meera, one quarterly contract.
- Homepage redesign from the landing-page thread applied (75321c3) plus its contrast fix (419ee49).

**Verified**
- Backend: 203 tests passed (11 new: full quote flow to one job, decline with reason and office notification,
  other customer / other organization / technician blocked, expired and withdrawn quotes refused, draft edits with
  version and recalculated totals; contract visit job with technician and notification, no second job on a rerun,
  far visits wait and later visits keep their day of month, cancelled and ended contracts stop, early next visit and
  end of period, portal and cross-organization isolation, bad dates/interval/equipment/technician refused).
- Frontend: `tsc`, `oxlint` clean; `vitest` 75 passed (4 new); browser tests 24 passed (new: Ravi sends a quote,
  Meera approves it in the portal, Ravi turns it into a job for Tara; a contract's visit job is created and Meera
  sees the contract and visit). The office accessibility test now covers the new pages and needed a longer timeout.

## 2026-11-28: Milestone 39, Hindi and English per user

**Done**
- V20: `users.language`; `PUT /api/v1/auth/me/language`; the user summary carries the language (D-080).
- Frontend `shared/i18n`: English text as key, about 300 Hindi entries, `{var}` fill-in, language switch in the
  header and on the sign-in page. Signed in, the choice is saved on the account; before sign-in, on the device.
- Shared pieces translate themselves (labels, buttons, alerts, dialogs, status badges, pager, toasts). Wrapped
  text on the technician app, customer portal (requests, visits, invoices, quotes, equipment, contracts), photos
  and signature, sign-in and password pages, notifications, home.
- Not yet: office and platform screens beyond the menu, server error details, notification texts and emails.

**Verified**
- Backend: 205 tests passed (2 new: a user saves Hindi and gets it back on `/me` and on the next login, without
  touching another user; a language other than en/hi is refused with 400, and without sign-in with 401).
- Frontend: `tsc`, `oxlint` clean; `vitest` 79 passed (4 new: fallback to English and variables, every Hindi
  entry keeps its variables, the switch saves on the account and the screen changes, a portal page and status badge
  in Hindi while the customer's own data stays as typed); browser tests 24 passed, then the new one passed on its
  own (Tara switches to Hindi on her phone; a fresh browser shows Hindi again after she signs in).

## 2026-11-28: Milestone 40, map, live technician location, day route

**Done**
- V21: customer site pin, `technician_locations` (latest only); `location` package with day map, day route and
  sharing endpoints (D-081).
- Frontend `features/map`: Leaflet + OpenStreetMap (lazy chunk), site pin card on the customer page (tap or paste
  a point), office Map page under Work (jobs, technicians, sites still without a pin), technician "Today's route"
  tab with directions and whole-route Google Maps link, "Share my location" on the technician home and route page.
  New texts in Hindi too. Demo data: Hotel Lakeview pinned in Pune, the cafe left unpinned.
- Fixed a timing bug in the forgot-password browser test (it could fill the login page's field before the new
  page appeared); this was the "transient flake" seen in Milestone 38.

**Verified**
- Backend: 208 tests passed (3 new: pin with version, both-or-neither, range, other organization 404, technician
  403; day map order with sites and technicians, each technician's route only theirs, declined visit leaves the route,
  other organization's map empty; sharing keeps one row, office sees it, other organization doesn't, old position
  hidden, stop deletes it, bad positions 400, non-technicians 403).
- Frontend: `tsc`, `oxlint` clean; `vitest` 86 passed (7 new); browser tests 27 passed (new: Tara's route on her
  phone with directions and her shared location; Ravi sees the job and Tara on the map and pins the cafe; map and
  route pages added to the accessibility checks). Map tiles are blocked in tests, so tile loading itself is not tested.

## 2026-11-28: Milestone 41, online invoice payment (Razorpay TEST mode)

**Done**
- V22 `online_payments` + method ONLINE; `RazorpayGateway` (only class talking to Razorpay, test keys only),
  `OnlinePaymentService` (order, checkout confirm, webhook, settle once), office notifications (D-082).
- Portal invoice: "Pay ₹X online" with Razorpay's checkout, test-mode note, Hindi texts. Office sees ONLINE payments.
- `.env.example` lists the three Razorpay variables, empty.

**Verified**
- Backend: 215 tests passed (7 new, against a fake Razorpay HTTP server: full pay with Basic auth and paise, secret
  never returned, recorded once across double confirm + webhook; forged and mismatched signatures, other customer
  404, office 403, manual ONLINE 400; webhook alone, unknown order, wrong amount, ignored events; balance changed ->
  REVIEW + notification; Razorpay down -> 502 and nothing stored; live key refused; HMAC known value).
- Frontend: `tsc`, `oxlint` clean; `vitest` 89 passed (3 new, fake checkout: pays and confirms, closed window,
  failed payment, hidden when off); browser tests 28 passed (new: no pay button without keys, forged webhook 400).
- **Not verified:** a real call to Razorpay's test servers. It needs the owner's test keys, and this sandbox's network
  currently blocks api.razorpay.com.

## 2026-11-28: Milestone 42, real email sending (SMTP, Gmail App Password)

**Done**
- `OPSPILOT_MAIL_MODE=smtp` + `OPSPILOT_SMTP_HOST/PORT/USERNAME/PASSWORD` now work from the `.env` file (the old
  `SPRING_MAIL_*` lines were ignored there). Own `JavaMailSender`: STARTTLS required, 465 = TLS, 10 s timeouts,
  App Password spaces removed, From = SMTP username with display name "OpsPilot". Fails fast when half-configured.
  Default stays `log` (D-083).
- Organization page (ADMIN): "Email sending" card says On/Off and sends a test email right away, to your own or a
  typed address, with a plain explanation when the password is wrong.
- `.env.example` and docker compose list the new variables; guide `localhost-demo/EMAIL-SETUP-HINGLISH.md`.

**Verified**
- Backend: 222 tests passed (+ 8 new: settings validation, and against a fake SMTP server: login with the pasted
  App Password, From header, test email, typed address, invalid address 400, wrong password 422, invitation delivered
  with its setup link and `sent_via=SMTP`).
- Frontend: `tsc`, `oxlint` clean; `vitest` 95 passed (4 new). Browser tests 28 passed with the backend in smtp mode
  reading its settings from `.env`: 17 real SMTP deliveries arrived at a local fake server.
- **Not verified:** sending through Gmail itself. It needs the owner's App Password, which stays on the laptop.
