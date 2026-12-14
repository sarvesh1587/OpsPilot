-- Emails can now also go out through the Gmail API over HTTPS (mail mode gmail-api), recorded as sent_via = 'GMAIL'.
ALTER TABLE email_outbox DROP CONSTRAINT ck_email_outbox_via;
ALTER TABLE email_outbox ADD CONSTRAINT ck_email_outbox_via CHECK (sent_via IS NULL OR sent_via IN ('SMTP', 'LOG', 'GMAIL'));
