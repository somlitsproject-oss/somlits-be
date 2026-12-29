CREATE SCHEMA IF NOT EXISTS identity;

CREATE TABLE identity.id_sequence (
  id_type    text   NOT NULL,
  scope      text   NOT NULL,
  last_value bigint NOT NULL CHECK (last_value > 0),
  PRIMARY KEY (id_type, scope)
);

CREATE TABLE identity.id_issued (
  id_value      text        PRIMARY KEY,
  id_type       text        NOT NULL,
  scope         text        NOT NULL,
  request_scope text        NOT NULL,
  seq           bigint      NOT NULL,
  request_key   text        NOT NULL UNIQUE,
  issued_by     text        NOT NULL,
  issued_at     timestamptz NOT NULL DEFAULT now(),
  UNIQUE (id_type, scope, seq)
);

DO $$ BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'somlits_app') THEN CREATE ROLE somlits_app NOLOGIN; END IF;
END $$;
GRANT USAGE ON SCHEMA identity TO somlits_app;
GRANT SELECT, INSERT, UPDATE ON identity.id_sequence TO somlits_app;
GRANT SELECT, INSERT ON identity.id_issued TO somlits_app;
