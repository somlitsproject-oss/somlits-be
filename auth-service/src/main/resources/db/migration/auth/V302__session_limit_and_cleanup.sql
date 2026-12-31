ALTER TABLE auth.refresh_token ADD COLUMN session_started_at timestamptz;
CREATE INDEX ON auth.otp_challenge (ticket_hash) WHERE ticket_hash IS NOT NULL;
CREATE INDEX ON auth.otp_challenge (created_at);
CREATE INDEX ON auth.otp_challenge (expires_at);
CREATE INDEX ON auth.refresh_token (expires_at);
-- Only used-up codes and tokens may be deleted; accounts and roles never are.
GRANT DELETE ON auth.otp_challenge, auth.refresh_token TO somlits_app;
