CREATE SCHEMA IF NOT EXISTS sync;

CREATE TABLE sync.device (
  number text PRIMARY KEY,
  serial text NOT NULL UNIQUE,
  model text NOT NULL,
  status text NOT NULL CHECK (status IN ('RECEIVED','ENROLLED','ACTIVE','LOST','RETIRED')),
  public_key text,
  officer_id uuid,
  district text,
  app_version int NOT NULL DEFAULT 0,
  waiting int NOT NULL DEFAULT 0,
  last_sync_at timestamptz,
  late_alerted_at timestamptz,
  added_at timestamptz NOT NULL
);
CREATE INDEX device_district ON sync.device (district, number);
CREATE INDEX device_late ON sync.device (last_sync_at) WHERE status = 'ACTIVE' AND late_alerted_at IS NULL;

CREATE TABLE sync.device_history (
  history_id bigserial PRIMARY KEY,
  device text NOT NULL,
  event text NOT NULL,
  officer_id uuid,
  district text,
  actor_id uuid,
  at timestamptz NOT NULL
);
CREATE INDEX device_history_device ON sync.device_history (device, history_id);

-- One small row for every record ever received, split by tablet so a sync ID is unique without a tablet clock.
CREATE TABLE sync.receipt (
  device text NOT NULL,
  sync_id uuid NOT NULL,
  record_type text NOT NULL,
  uploaded_by uuid NOT NULL,
  content_hash text NOT NULL,
  status text NOT NULL CHECK (status IN ('PENDING','SYNCED','FAILED','CONFLICT')),
  code text,
  reason text,
  temp_number text,
  permanent_number text,
  flags text,
  captured_at timestamptz NOT NULL,
  received_at timestamptz NOT NULL,
  decided_at timestamptz,
  result_seq bigint,
  PRIMARY KEY (device, sync_id)
) PARTITION BY HASH (device);
DO $$
BEGIN
  FOR i IN 0..15 LOOP
    EXECUTE format('CREATE TABLE sync.receipt_%s PARTITION OF sync.receipt FOR VALUES WITH (MODULUS 16, REMAINDER %s)', i, i);
  END LOOP;
END $$;
CREATE SEQUENCE sync.result_seq;
CREATE INDEX receipt_result ON sync.receipt (device, uploaded_by, result_seq) WHERE result_seq IS NOT NULL;
CREATE INDEX receipt_refused ON sync.receipt (device) WHERE status IN ('FAILED','CONFLICT');
CREATE INDEX receipt_temp ON sync.receipt (device, temp_number) WHERE temp_number IS NOT NULL;

-- Record contents, split by month of arrival; old months are dropped whole.
CREATE TABLE sync.content (
  device text NOT NULL,
  sync_id uuid NOT NULL,
  received_at timestamptz NOT NULL,
  body text NOT NULL,
  PRIMARY KEY (received_at, device, sync_id)
) PARTITION BY RANGE (received_at);

CREATE TABLE sync.rejected_content (
  device text NOT NULL,
  sync_id uuid NOT NULL,
  body text NOT NULL,
  rejected_at timestamptz NOT NULL,
  PRIMARY KEY (device, sync_id)
);

-- Open work only.
CREATE TABLE sync.queue (
  ordinal bigserial PRIMARY KEY,
  device text NOT NULL,
  sync_id uuid NOT NULL,
  priority boolean NOT NULL,
  attempts int NOT NULL DEFAULT 0,
  officer_id uuid,
  district text,
  captured_at timestamptz NOT NULL,
  received_at timestamptz NOT NULL,
  UNIQUE (device, sync_id)
);
CREATE INDEX queue_order ON sync.queue (device, priority DESC, attempts, captured_at, ordinal);
CREATE INDEX queue_age ON sync.queue (received_at);

-- One row for each tablet with waiting records, so one worker takes its records in order.
CREATE TABLE sync.work (
  device text PRIMARY KEY,
  next_at timestamptz NOT NULL,
  lease_until timestamptz,
  tries int NOT NULL DEFAULT 0
);
CREATE INDEX work_due ON sync.work (next_at);

CREATE TABLE sync.tmp_link (
  temp_number text PRIMARY KEY,
  permanent_number text NOT NULL,
  device text NOT NULL,
  sync_id uuid NOT NULL,
  linked_at timestamptz NOT NULL
);
CREATE INDEX tmp_link_permanent ON sync.tmp_link (permanent_number);

GRANT USAGE ON SCHEMA sync TO somlits_app;
GRANT SELECT, INSERT, UPDATE ON sync.device, sync.receipt TO somlits_app;
GRANT SELECT, INSERT ON sync.device_history, sync.content, sync.rejected_content, sync.tmp_link TO somlits_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON sync.queue, sync.work TO somlits_app;
GRANT USAGE ON SEQUENCE sync.device_history_history_id_seq, sync.queue_ordinal_seq, sync.result_seq TO somlits_app;
