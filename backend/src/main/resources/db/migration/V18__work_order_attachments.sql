-- V18: photos, files and the customer's signature on a job (Milestone 37, D-078).
-- The bytes live in file storage (a folder now, S3 later); this table holds what they are and who may see them.

CREATE TABLE work_order_attachments (
    id              UUID          PRIMARY KEY,
    tenant_id       UUID          NOT NULL,
    work_order_id   UUID          NOT NULL,
    kind            VARCHAR(20)   NOT NULL,          -- PHOTO | FILE | SIGNATURE
    file_name       VARCHAR(200)  NOT NULL,          -- shown to people, never used as a path
    content_type    VARCHAR(100)  NOT NULL,          -- detected from the bytes, not taken from the browser
    size_bytes      BIGINT        NOT NULL,
    sha256          CHAR(64)      NOT NULL,
    storage_key     VARCHAR(200)  NOT NULL,          -- tenant/work order/attachment ids only
    signed_by_name  VARCHAR(150),                    -- SIGNATURE: who signed
    uploaded_by     UUID          NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL,

    CONSTRAINT fk_wo_attachments_work_order FOREIGN KEY (tenant_id, work_order_id)
        REFERENCES work_orders (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uq_wo_attachments_storage_key UNIQUE (storage_key),
    CONSTRAINT ck_wo_attachments_kind CHECK (kind IN ('PHOTO', 'FILE', 'SIGNATURE')),
    CONSTRAINT ck_wo_attachments_size CHECK (size_bytes > 0),
    CONSTRAINT ck_wo_attachments_signer CHECK ((kind = 'SIGNATURE') = (signed_by_name IS NOT NULL))
);
CREATE INDEX ix_wo_attachments_work_order ON work_order_attachments (tenant_id, work_order_id, created_at);
-- one signature per job: signing again replaces it
CREATE UNIQUE INDEX uq_wo_attachments_signature ON work_order_attachments (tenant_id, work_order_id)
    WHERE kind = 'SIGNATURE';
