-- V17: what an invoice needs to be a proper tax invoice (Milestone 36, D-076).
-- The organization's own address, tax number (GSTIN in India) and a footer note (bank details, terms),
-- and the customer's tax number for business-to-business invoices. All optional: small companies may not be registered.

ALTER TABLE tenants ADD COLUMN address      VARCHAR(300);
ALTER TABLE tenants ADD COLUMN tax_id       VARCHAR(30);
ALTER TABLE tenants ADD COLUMN invoice_note VARCHAR(1000);

ALTER TABLE customers ADD COLUMN tax_id VARCHAR(30);
