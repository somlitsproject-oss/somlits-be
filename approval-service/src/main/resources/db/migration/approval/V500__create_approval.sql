CREATE SCHEMA IF NOT EXISTS approval;

CREATE TABLE approval.approval_type (
  type_code text PRIMARY KEY, name text NOT NULL, owner_service text NOT NULL, target_days int NOT NULL,
  same_day boolean NOT NULL, reminder_days int NOT NULL, can_switch_off boolean NOT NULL
);
CREATE TABLE approval.type_choice (
  type_code text NOT NULL REFERENCES approval.approval_type, choice_code text NOT NULL,
  result text NOT NULL CHECK (result IN ('APPROVED', 'RETURNED', 'REJECTED')), reason_required boolean NOT NULL,
  PRIMARY KEY (type_code, choice_code)
);
CREATE TABLE approval.route (
  type_code text NOT NULL REFERENCES approval.approval_type,
  tier text NOT NULL CHECK (tier IN ('PRIMARY', 'SECONDARY', 'ADMIN')),
  role_code text NOT NULL, scope_level text NOT NULL, account_id uuid,
  PRIMARY KEY (type_code, tier)
);

-- History: split by the month the request was made, so a whole month can be archived together.
CREATE TABLE approval.request (
  request_id uuid NOT NULL, request_created_at timestamptz NOT NULL, type_code text NOT NULL,
  requester_id uuid NOT NULL, subject_type text NOT NULL, subject_id text NOT NULL, district_code text,
  channel text, device_id text, checks jsonb NOT NULL, excluded text NOT NULL, status text NOT NULL,
  round int NOT NULL, due_at timestamptz, decided_at timestamptz,
  PRIMARY KEY (request_id, request_created_at)
) PARTITION BY RANGE (request_created_at);
CREATE TABLE approval.decision (
  request_id uuid NOT NULL, request_created_at timestamptz NOT NULL, round int NOT NULL, choice text NOT NULL,
  result text NOT NULL, decided_by uuid NOT NULL, tier text NOT NULL, decided_at timestamptz NOT NULL,
  device_id text, reason text, note text, override_reason text,
  PRIMARY KEY (request_id, request_created_at, round)
) PARTITION BY RANGE (request_created_at);
CREATE SEQUENCE approval.history_id;
CREATE TABLE approval.history (
  history_id bigint NOT NULL DEFAULT nextval('approval.history_id'), request_id uuid NOT NULL,
  request_created_at timestamptz NOT NULL, at timestamptz NOT NULL, event text NOT NULL, actor_id uuid,
  detail text, PRIMARY KEY (history_id, request_created_at)
) PARTITION BY RANGE (request_created_at);
CREATE INDEX ON approval.history (request_id);
CREATE INDEX request_completed ON approval.request (request_created_at DESC, request_id DESC) WHERE status <> 'PENDING';

-- Open work only: small tables that stay small however long the history grows.
CREATE TABLE approval.open_request (
  request_id uuid PRIMARY KEY, type_code text NOT NULL, subject_type text NOT NULL, subject_id text NOT NULL,
  requester_id uuid NOT NULL, excluded text NOT NULL, due_at timestamptz NOT NULL, round int NOT NULL,
  UNIQUE (type_code, subject_type, subject_id)
);
CREATE INDEX ON approval.open_request (due_at, request_id);
CREATE TABLE approval.assignment (
  request_id uuid NOT NULL, tier text NOT NULL, type_code text NOT NULL, role_code text NOT NULL,
  scope_level text NOT NULL, scope_code text COLLATE "C" NOT NULL, account_id uuid,
  active_from timestamptz NOT NULL, due_at timestamptz NOT NULL,
  PRIMARY KEY (request_id, tier)
);
CREATE INDEX ON approval.assignment (role_code, scope_code, due_at, request_id);
CREATE INDEX ON approval.assignment (role_code, due_at, request_id);
CREATE INDEX ON approval.assignment (account_id, due_at) WHERE account_id IS NOT NULL;

CREATE TABLE approval.request_key (
  owner_service text NOT NULL, request_key text NOT NULL, request_id uuid NOT NULL,
  PRIMARY KEY (owner_service, request_key)
);
CREATE TABLE approval.outcome_outbox (
  outbox_id bigserial PRIMARY KEY, request_id uuid NOT NULL, owner_service text NOT NULL, body text NOT NULL,
  attempts int NOT NULL DEFAULT 0, next_attempt_at timestamptz NOT NULL
);
CREATE INDEX ON approval.outcome_outbox (next_attempt_at);

GRANT USAGE ON SCHEMA approval TO somlits_app;
GRANT SELECT ON approval.approval_type, approval.type_choice TO somlits_app;
GRANT SELECT, INSERT, UPDATE ON approval.route, approval.request TO somlits_app;
GRANT SELECT, INSERT ON approval.decision, approval.history, approval.request_key TO somlits_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON approval.open_request, approval.assignment, approval.outcome_outbox TO somlits_app;
GRANT USAGE ON SEQUENCE approval.history_id, approval.outcome_outbox_outbox_id_seq TO somlits_app;
