DO $$ BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'somlits_app') THEN CREATE ROLE somlits_app NOLOGIN; END IF;
END $$;
CREATE SCHEMA IF NOT EXISTS outbox;
CREATE TABLE outbox.audit_outbox (entry_id uuid PRIMARY KEY, payload text NOT NULL, created_at timestamptz NOT NULL DEFAULT now());
GRANT USAGE ON SCHEMA outbox TO somlits_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON outbox.audit_outbox TO somlits_app;
