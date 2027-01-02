CREATE TABLE approval.holiday (day date PRIMARY KEY, name text NOT NULL);
GRANT SELECT, INSERT, DELETE ON approval.holiday TO somlits_app;

ALTER TABLE approval.assignment ADD COLUMN remind_at timestamptz, ADD COLUMN reminded_at timestamptz,
  ADD COLUMN escalated_at timestamptz;
-- Only rows still waiting for their notice are indexed, so the job stays quick however much is open.
CREATE INDEX assignment_to_remind ON approval.assignment (remind_at) WHERE reminded_at IS NULL AND remind_at IS NOT NULL;
CREATE INDEX assignment_to_escalate ON approval.assignment (active_from) WHERE escalated_at IS NULL AND tier <> 'PRIMARY';
CREATE INDEX assignment_escalated ON approval.assignment (request_id) WHERE escalated_at IS NOT NULL;
