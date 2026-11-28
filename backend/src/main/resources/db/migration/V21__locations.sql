-- Milestone 40 (D-081): where a customer's site is, and where each technician is right now.

-- Site pin, set by the office on a map. No outside address lookup: addresses never leave OpsPilot.
ALTER TABLE customers
    ADD COLUMN latitude  NUMERIC(8, 6),
    ADD COLUMN longitude NUMERIC(9, 6),
    ADD CONSTRAINT ck_customers_location CHECK (
        (latitude IS NULL AND longitude IS NULL)
        OR (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180));

-- Only the LATEST position per technician, and only while they share it. Stopping deletes the row:
-- OpsPilot keeps no trail of where people have been.
CREATE TABLE technician_locations (
    tenant_id     UUID          NOT NULL,
    user_id       UUID          NOT NULL,
    latitude      NUMERIC(8, 6) NOT NULL,
    longitude     NUMERIC(9, 6) NOT NULL,
    accuracy_m    INTEGER,
    recorded_at   TIMESTAMPTZ   NOT NULL,

    CONSTRAINT pk_technician_locations PRIMARY KEY (tenant_id, user_id),
    CONSTRAINT fk_technician_locations_user FOREIGN KEY (tenant_id, user_id) REFERENCES users (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_technician_locations_lat CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_technician_locations_lng CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_technician_locations_accuracy CHECK (accuracy_m IS NULL OR accuracy_m >= 0)
);
