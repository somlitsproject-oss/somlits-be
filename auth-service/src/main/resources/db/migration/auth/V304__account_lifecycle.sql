-- A keeper's access can end on a date; a closed account keeps its record (FR-UR-54, FR-UR-100).
ALTER TABLE auth.auth_account ADD COLUMN valid_until timestamptz;
-- What staff details and phone numbers were before a change. Never updated or deleted.
CREATE TABLE auth.account_history (
  history_id bigserial PRIMARY KEY, account_id uuid NOT NULL REFERENCES auth.auth_account,
  full_name text, national_id text, phone text, office text, job text,
  changed_by uuid, changed_at timestamptz NOT NULL
);
CREATE INDEX ON auth.account_history (account_id);
ALTER TABLE auth.login_attempt ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();
CREATE INDEX ON auth.login_attempt (updated_at);
GRANT SELECT, INSERT ON auth.account_history TO somlits_app;
GRANT USAGE ON SEQUENCE auth.account_history_history_id_seq TO somlits_app;
GRANT DELETE ON auth.login_attempt TO somlits_app;
