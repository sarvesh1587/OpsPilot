# Implementation Roadmap

Each milestone follows: requirement → architecture → entities → DTOs/API contracts → backend →
unit tests → integration tests → API testing → frontend → security review → docs.
The next milestone starts only when the current one works and has been reviewed.

| # | Milestone | Status |
|---|-----------|--------|
| 0 | Project foundation (monorepo, Spring Boot, React, PostgreSQL, Flyway, health) | **Done** (2026-11-25) |
| 1 | Core schema design: tenants, users, roles; DATABASE_DESIGN.md; API contracts; global exception handling | **Done** (2026-11-25): error handling, approved schema in V2, tenant/user entities + repositories |
| 2 | Authentication: JWT access + refresh tokens, BCrypt, tenant context from token | **Done** (backend, 2026-11-25); frontend login screen pending |
| 3 | Tenant management (SUPER_ADMIN) + initial Admin creation + cross-tenant tests | **Done** (backend, 2026-11-25) |
| 4 | User / employee management (ADMIN): invite MANAGER/TECHNICIAN, list, disable, resend invitation | **Done** (backend, 2026-11-25) |
| 5 | Customers and customer login users (invitation-based registration) | **Done** (backend, 2026-11-25) |
| 6 | Assets | **Done** (backend, 2026-11-25) |
| 7 | Service requests (raise, approve, reject) | **Done** (backend, 2026-11-25) |
| 8 | Work orders + multi-technician assignment, accept/reject | **Done** (backend, 2026-11-25) |
| 9 | Scheduling | **Done** (backend, 2026-11-25) |
| 10 | Inventory: warehouses, stock, auditable movements, concurrency-safe deduction | **Done** (backend, 2026-11-25) |
| 11 | Billing: manual invoices after review, partial payments (BigDecimal) | **Done** (backend, 2026-11-25) |
| 12 | Notifications (Spring Mail; Kafka + outbox when justified) | **Done** (backend, 2026-11-25): outbox + worker; Kafka not justified yet (D-040) |
| 13 | Reporting | **Done** (backend, 2026-11-25) |
| 14 | Redis / Kafka / DLQ hardening where justified | **Done** (backend, 2026-11-26): login throttling, dead-letter retry; Redis/Kafka not justified yet (D-045) |
| 15 | CI (GitHub Actions), containerisation, observability (Prometheus/Grafana) | **Done** (2026-11-26): workflow written, not run on GitHub (no remote) |
| 17 | Frontend foundation: login, session refresh, invitation page, role-based layout, notifications | **Done** (2026-11-26) |
| 18 | Backend gaps (transfer deadlock test, refresh-token cleanup, invitation emails) + employee and customer screens | **Done** (2026-11-26) |
| 19 | Service request, work order and schedule screens (office) | **Done** (2026-11-26) |
| 20 | Technician app (phone-first): my jobs, accept/decline/start/complete, parts, my schedule | **Done** (2026-11-26) |
| 21 | Customer portal: requests (new, follow, cancel), visits, equipment, invoices | **Done** (2026-11-26) |
| 22 | Equipment (assets) screens for the office, also on the customer page | **Done** (2026-11-26) |
| 23 | Inventory screens: stock (receive, transfer, adjust), items, stores and vans, ledger | **Done** (2026-11-26) |
| 24 | Billing screens: invoices, drafts from jobs or blank, line editor, issue, payments, void | **Done** (2026-11-26) |
| 25 | Reports screen and office dashboard numbers | **Done** (2026-11-26) |
| 26 | Platform screens: organizations list, register with first admin, suspend/reactivate | **Done** (2026-11-26) |
| 27 | One-command demo data (`scripts/seed-demo.mjs`) + Playwright browser tests in the repo | **Done** (2026-11-27) |
| 28 | Design system: petrol/amber tokens, fonts, dark mode, every screen restyled | **Done** (2026-11-27) |
| 29 | Role layouts: dark office sidebar, technician bottom tabs, customer portal top nav | **Done** (2026-11-27) |
| 30 | Ctrl+K search, one Create button, toast messages | **Done** (2026-11-27) |
| 31 | Charts on dashboard and reports (real data), loading skeletons, empty states | **Done** (2026-11-27) |
| 32 | Accessibility pass (automatic checks in browser tests), keyboard test | **Done** (2026-11-27) |
| 33 | Code splitting: lazy page chunks, browser tests on the production build | **Done** (2026-11-27) |
| 34 | Suppliers, purchase orders, receiving into stock, reorder suggestions | **Done** (2026-11-27) |
| 35 | Public homepage, forgot/change password, company sign-up, per-IP rate limit | **Done** (2026-11-27) |
| 36 | Printable GST invoice (Save as PDF), organization details, CSV exports | **Done** (2026-11-27) |
| 37 | Job photos, office files and customer signature (technician phone, office, portal) | **Done** (2026-11-27) |
| 38 | Quotes approved in the portal, AMC contracts with automatic visit jobs | **Done** (2026-11-28) |
| 39 | Hindi and English, chosen per user (technician app, customer portal, menus, sign-in) | **Done** (2026-11-28) |
| 40 | Map: site pins, live technician location (only while shared), office day map, technician day route | **Done** (2026-11-28) |
| 41 | Customers pay invoices online, Razorpay TEST mode (order, signature check, webhook) | **Done** (2026-11-28); live check with real test keys waiting for the owner |
| next | Polish from real use; deploy (needs your go-ahead: AWS account, real email) | Waiting |
| 16 | AWS deployment with Terraform | **Done as code** (2026-11-26): validated + offline tests; **not applied** (needs an AWS account and your go-ahead) |

Frontend layouts (Platform Admin, Employee, Technician mobile, Customer portal) are built alongside
the backend milestones that need them.
