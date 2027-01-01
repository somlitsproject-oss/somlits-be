-- The relay takes the oldest entries first; without this a long queue is sorted on every run.
CREATE INDEX audit_outbox_created ON outbox.audit_outbox (created_at);
