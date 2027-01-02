-- An account asked for by a supervisor, waiting for approval A3 (FR-UR-94).
CREATE TABLE auth.staff_request (
  request_id uuid PRIMARY KEY,
  approval_id uuid,
  requested_by uuid NOT NULL,
  status text NOT NULL CHECK (status IN ('PENDING', 'RETURNED', 'APPROVED', 'REJECTED', 'FAILED')),
  round int NOT NULL,
  -- False until the approval service has answered for this round.
  sent boolean NOT NULL DEFAULT false,
  entra_object_id text NOT NULL,
  details jsonb NOT NULL,
  account_id uuid,
  reason text,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL
);
-- One open request for each sign-in.
CREATE UNIQUE INDEX staff_request_open ON auth.staff_request (entra_object_id) WHERE status IN ('PENDING', 'RETURNED');
GRANT SELECT, INSERT, UPDATE, DELETE ON auth.staff_request TO somlits_app;
-- The approval service asks who holds a role.
CREATE INDEX role_assignment_role ON auth.role_assignment (role_code, scope_level, scope_code) WHERE revoked_at IS NULL;
