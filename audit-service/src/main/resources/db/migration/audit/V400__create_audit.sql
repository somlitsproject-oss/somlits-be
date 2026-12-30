CREATE SCHEMA IF NOT EXISTS audit;
CREATE SEQUENCE audit.event_no;

CREATE TABLE audit.audit_entry (
  entry_id uuid NOT NULL, event_no bigint NOT NULL, occurred_at timestamptz NOT NULL,
  recorded_at timestamptz NOT NULL DEFAULT now(), action text NOT NULL, outcome text NOT NULL,
  actor_id uuid, actor_label text NOT NULL, actor_role text, channel text NOT NULL, device_id text,
  ip_address text, latitude numeric(9,6), longitude numeric(9,6), district_code text,
  record_type text, record_id text, old_value text, new_value text, reason text, correlation_id text NOT NULL,
  PRIMARY KEY (entry_id, occurred_at)
) PARTITION BY RANGE (occurred_at);

CREATE TABLE audit.audit_entry_default PARTITION OF audit.audit_entry DEFAULT;
DO $$
DECLARE m date := date '2026-01-01';
BEGIN
  WHILE m < date '2029-01-01' LOOP
    EXECUTE format('CREATE TABLE audit.%I PARTITION OF audit.audit_entry FOR VALUES FROM (%L) TO (%L)',
      'audit_entry_' || to_char(m, 'YYYY_MM'), m::text || ' 00:00+00', (m + interval '1 month')::date::text || ' 00:00+00');
    m := (m + interval '1 month')::date;
  END LOOP;
END $$;

CREATE INDEX ON audit.audit_entry (record_type, record_id, occurred_at DESC);
CREATE INDEX ON audit.audit_entry (actor_id, occurred_at DESC);
CREATE INDEX ON audit.audit_entry (occurred_at DESC);

CREATE TABLE audit.audit_entry_id (entry_id uuid PRIMARY KEY);
CREATE TABLE audit.audit_pending (event_no bigint PRIMARY KEY, entry_id uuid NOT NULL, occurred_at timestamptz NOT NULL);
CREATE TABLE audit.audit_chain (
  chain_no bigint PRIMARY KEY, entry_id uuid NOT NULL UNIQUE, occurred_at timestamptz NOT NULL,
  version int NOT NULL, prev_hash bytea NOT NULL, hash bytea NOT NULL, sealed_at timestamptz NOT NULL
);
CREATE TABLE audit.audit_anchor (anchored_at timestamptz PRIMARY KEY, chain_no bigint NOT NULL, hash bytea NOT NULL, location text NOT NULL);

CREATE FUNCTION audit.refuse_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'The audit trail is append-only';
END $$;
CREATE TRIGGER no_change BEFORE UPDATE OR DELETE ON audit.audit_entry FOR EACH ROW EXECUTE FUNCTION audit.refuse_change();
CREATE TRIGGER no_truncate BEFORE TRUNCATE ON audit.audit_entry FOR EACH STATEMENT EXECUTE FUNCTION audit.refuse_change();
CREATE TRIGGER no_change BEFORE UPDATE OR DELETE ON audit.audit_chain FOR EACH ROW EXECUTE FUNCTION audit.refuse_change();
CREATE TRIGGER no_truncate BEFORE TRUNCATE ON audit.audit_chain FOR EACH STATEMENT EXECUTE FUNCTION audit.refuse_change();

GRANT USAGE ON SCHEMA audit TO somlits_app;
GRANT SELECT, INSERT ON audit.audit_entry, audit.audit_entry_id, audit.audit_chain, audit.audit_anchor TO somlits_app;
GRANT SELECT ON audit.audit_entry_default TO somlits_app;
GRANT SELECT, INSERT, DELETE ON audit.audit_pending TO somlits_app;
GRANT USAGE ON SEQUENCE audit.event_no TO somlits_app;
