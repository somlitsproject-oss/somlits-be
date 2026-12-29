CREATE SCHEMA IF NOT EXISTS auth;

CREATE TABLE auth.auth_account (
  account_id uuid PRIMARY KEY, kind text NOT NULL, phone text UNIQUE, pin_hash text,
  external_issuer text, external_subject text, person_ref uuid, status text NOT NULL, created_at timestamptz NOT NULL,
  UNIQUE (external_issuer, external_subject)
);
CREATE TABLE auth.login_attempt (phone text PRIMARY KEY, failed_count int NOT NULL, locked_until timestamptz);
CREATE TABLE auth.otp_challenge (
  challenge_id uuid PRIMARY KEY, phone text NOT NULL, code_hash text NOT NULL, attempts int NOT NULL,
  expires_at timestamptz NOT NULL, used_at timestamptz, ticket_hash text, ticket_expires timestamptz,
  created_at timestamptz NOT NULL
);
CREATE INDEX ON auth.otp_challenge (phone, created_at DESC);
CREATE TABLE auth.refresh_token (
  token_hash text PRIMARY KEY, account_id uuid NOT NULL REFERENCES auth.auth_account,
  session_id uuid NOT NULL, expires_at timestamptz NOT NULL, used_at timestamptz, revoked_at timestamptz
);
CREATE INDEX ON auth.refresh_token (session_id);
CREATE INDEX ON auth.refresh_token (account_id);
CREATE TABLE auth.role_assignment (
  assignment_id uuid PRIMARY KEY, account_id uuid NOT NULL REFERENCES auth.auth_account,
  role_code text NOT NULL, scope_level text NOT NULL, scope_code text NOT NULL,
  valid_from timestamptz NOT NULL, valid_to timestamptz, granted_by uuid, revoked_at timestamptz, revoked_by uuid
);
CREATE INDEX ON auth.role_assignment (account_id);

GRANT SELECT, INSERT, UPDATE ON auth.auth_account, auth.login_attempt, auth.otp_challenge,
  auth.refresh_token, auth.role_assignment TO somlits_app;
GRANT USAGE ON SCHEMA auth TO somlits_app;
