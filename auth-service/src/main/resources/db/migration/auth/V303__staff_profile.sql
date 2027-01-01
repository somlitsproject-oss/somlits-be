-- The STAFFDB fields auth needs. Phone and national ID may belong to one account only (FR-UR-81).
CREATE TABLE auth.staff_profile (
  account_id uuid PRIMARY KEY REFERENCES auth.auth_account,
  staff_number text NOT NULL UNIQUE, full_name text NOT NULL, national_id text NOT NULL UNIQUE,
  phone text NOT NULL UNIQUE, office text NOT NULL, job text NOT NULL,
  created_by uuid, created_at timestamptz NOT NULL
);
ALTER TABLE auth.role_assignment ADD COLUMN acting boolean NOT NULL DEFAULT false;
GRANT SELECT, INSERT, UPDATE ON auth.staff_profile TO somlits_app;
