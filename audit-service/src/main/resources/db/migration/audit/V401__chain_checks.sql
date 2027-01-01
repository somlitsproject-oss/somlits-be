-- Results of the chain check, so a failure is still shown after a restart.
CREATE TABLE audit.audit_check (
  check_no bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, checked_at timestamptz NOT NULL, ok boolean NOT NULL,
  checked_through bigint NOT NULL, broken_at bigint, problem text
);
-- Entries the service would not take. The sender keeps them; this only makes them visible.
CREATE TABLE audit.audit_refused (
  entry_id uuid PRIMARY KEY, refused_at timestamptz NOT NULL DEFAULT now(), problem text NOT NULL
);
GRANT SELECT, INSERT ON audit.audit_check, audit.audit_refused TO somlits_app;
