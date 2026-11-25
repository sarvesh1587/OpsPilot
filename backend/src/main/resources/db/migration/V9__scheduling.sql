-- V9: scheduling. A work order gets a visit window; a technician can never be booked on two overlapping visits.
-- Design: docs/DATABASE_DESIGN.md section 3.10.

-- btree_gist lets an exclusion constraint combine "=" on UUIDs with "&&" (overlaps) on time ranges.
-- Ships with PostgreSQL (contrib) and is allowed on managed services such as AWS RDS.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- 1) the planned visit window of the job
ALTER TABLE work_orders ADD COLUMN scheduled_start TIMESTAMPTZ;
ALTER TABLE work_orders ADD COLUMN scheduled_end   TIMESTAMPTZ;
ALTER TABLE work_orders ADD CONSTRAINT ck_work_orders_schedule
    CHECK ((scheduled_start IS NULL AND scheduled_end IS NULL)
        OR (scheduled_start IS NOT NULL AND scheduled_end IS NOT NULL AND scheduled_end > scheduled_start));

-- 2) the time each technician is blocked by that job. A copy of the job's window, kept by the application ONLY while
--    the technician is on the job (PENDING/ACCEPTED) and the job is not finished; NULL otherwise.
ALTER TABLE work_order_assignments ADD COLUMN busy_start TIMESTAMPTZ;
ALTER TABLE work_order_assignments ADD COLUMN busy_end   TIMESTAMPTZ;
ALTER TABLE work_order_assignments ADD CONSTRAINT ck_wo_assignments_busy
    CHECK ((busy_start IS NULL AND busy_end IS NULL)
        OR (busy_start IS NOT NULL AND busy_end IS NOT NULL AND busy_end > busy_start));
ALTER TABLE work_order_assignments ADD CONSTRAINT ck_wo_assignments_busy_only_on_job
    CHECK (busy_start IS NULL OR status IN ('PENDING', 'ACCEPTED'));

-- 3) the rule itself: no two blocking rows of the same technician may overlap.
--    '[)' = start included, end excluded, so 10:00-12:00 and 12:00-14:00 do NOT overlap.
--    Enforced by PostgreSQL even for two transactions running at the same moment.
ALTER TABLE work_order_assignments ADD CONSTRAINT ex_wo_assignments_no_double_booking
    EXCLUDE USING gist (
        tenant_id WITH =,
        technician_id WITH =,
        tstzrange(busy_start, busy_end, '[)') WITH &&
    ) WHERE (busy_start IS NOT NULL);

-- Calendar: "jobs of my organization in this date range"
CREATE INDEX ix_work_orders_tenant_schedule ON work_orders (tenant_id, scheduled_start)
    WHERE scheduled_start IS NOT NULL;
