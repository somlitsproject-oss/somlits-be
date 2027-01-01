-- A check result counts only with the service's signature: the app account can insert rows of its own.
ALTER TABLE audit.audit_check ADD COLUMN mac bytea;
-- Searches by action or by record ID alone.
CREATE INDEX ON audit.audit_entry (action, occurred_at DESC);
CREATE INDEX ON audit.audit_entry (record_id, occurred_at DESC);
