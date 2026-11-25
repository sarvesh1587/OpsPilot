# Database Design

**Status: pending.** The schema is designed in Milestone 1, before any entity is written.

## What exists today

| Object | Created by | Purpose |
|--------|-----------|---------|
| `flyway_schema_history` | Flyway | Records which migrations have run |
| `V1__baseline.sql` | us | Baseline marker, creates nothing |

## Rules already approved (apply to every future table)

- Every tenant-owned table has `tenant_id NOT NULL` with a foreign key to `tenants`.
- Composite foreign keys `(tenant_id, id)` to prevent a row in tenant A referencing a row in tenant B.
- Indexes start with `tenant_id` for tenant-scoped queries.
- Money: `NUMERIC(19,2)` ↔ `BigDecimal`. Timestamps: `TIMESTAMPTZ` ↔ `Instant`/`OffsetDateTime`.
- No careless `ON DELETE CASCADE`; prefer soft status changes for business records.
- Inventory movements are append-only (audit trail).
- Every schema change is a new Flyway migration.
