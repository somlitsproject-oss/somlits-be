ALTER TABLE auth.login_attempt ADD COLUMN lock_count int NOT NULL DEFAULT 0, ADD COLUMN lock_count_since timestamptz;
