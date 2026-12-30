CREATE SCHEMA IF NOT EXISTS platform;

CREATE TABLE platform.setting_definition (
  key text PRIMARY KEY, type text NOT NULL, default_value text NOT NULL,
  min_value text, max_value text, lowest_level text NOT NULL, description text NOT NULL
);
CREATE TABLE platform.setting_value (
  value_id uuid PRIMARY KEY, key text NOT NULL REFERENCES platform.setting_definition,
  scope_level text NOT NULL, scope_code text NOT NULL, value text NOT NULL, version int NOT NULL,
  reason text NOT NULL, changed_by uuid, valid_from timestamptz NOT NULL, valid_to timestamptz
);
CREATE UNIQUE INDEX setting_value_open ON platform.setting_value (key, scope_level, scope_code) WHERE valid_to IS NULL;

CREATE SEQUENCE platform.code_revision;
CREATE TABLE platform.code_item (
  list_name text NOT NULL, code text NOT NULL, label_so text NOT NULL, label_en text NOT NULL, label_ar text,
  active boolean NOT NULL, revision bigint NOT NULL, PRIMARY KEY (list_name, code)
);
CREATE TABLE platform.org_unit (
  code text PRIMARY KEY, level text NOT NULL, name text NOT NULL, parent_code text REFERENCES platform.org_unit,
  active boolean NOT NULL
);
CREATE TABLE platform.office (
  office_id uuid PRIMARY KEY, name text NOT NULL, level text NOT NULL, org_unit_code text REFERENCES platform.org_unit,
  contact text, active boolean NOT NULL
);
CREATE TABLE platform.office_coverage (
  district_code text NOT NULL REFERENCES platform.org_unit, office_id uuid NOT NULL REFERENCES platform.office,
  valid_from timestamptz NOT NULL, valid_to timestamptz
);
CREATE UNIQUE INDEX office_coverage_open ON platform.office_coverage (district_code) WHERE valid_to IS NULL;

INSERT INTO platform.setting_definition VALUES
 ('auth.pin.max-attempts','INTEGER','5','3','10','NATIONAL','Wrong PIN tries before the account is locked'),
 ('auth.pin.lock-duration','DURATION','PT15M','PT5M','PT24H','NATIONAL','How long a locked account stays locked'),
 ('auth.otp.length','INTEGER','6','6','8','NATIONAL','Digits in an SMS code'),
 ('auth.otp.ttl','DURATION','PT5M','PT1M','PT10M','NATIONAL','How long an SMS code is valid'),
 ('auth.otp.max-attempts','INTEGER','5','3','10','NATIONAL','Wrong tries allowed for one SMS code'),
 ('auth.otp.max-sends-per-hour','INTEGER','3','1','10','NATIONAL','SMS codes one phone may request per hour'),
 ('auth.access-token.ttl','DURATION','PT15M','PT5M','PT60M','NATIONAL','Life of an access token'),
 ('auth.refresh-token.ttl','DURATION','P30D','P1D','P90D','NATIONAL','Life of a refresh token'),
 ('auth.idle-timeout','DURATION','PT15M','PT5M','PT60M','NATIONAL','Idle time before sign-out'),
 ('registration.self-service.enabled','BOOLEAN','true',NULL,NULL,'DISTRICT','Farmers may register themselves'),
 ('approval.A1.required','BOOLEAN','true',NULL,NULL,'DISTRICT','Approval A1 is required'),
 ('approval.A2.required','BOOLEAN','true',NULL,NULL,'DISTRICT','Approval A2 is required'),
 ('approval.A3.required','BOOLEAN','true',NULL,NULL,'DISTRICT','Approval A3 is required'),
 ('device.max-days-without-sync','INTEGER','14','1','14','NATIONAL','Days a tablet may work without sync');

INSERT INTO platform.code_item VALUES
 ('species','CAMEL','Geel','Camel',NULL,true,nextval('platform.code_revision')),
 ('species','CATTLE','Lo''','Cattle',NULL,true,nextval('platform.code_revision')),
 ('species','SHEEP','Ido','Sheep',NULL,true,nextval('platform.code_revision')),
 ('species','GOAT','Ari','Goat',NULL,true,nextval('platform.code_revision'));

GRANT USAGE ON SCHEMA platform TO somlits_app;
GRANT SELECT ON platform.setting_definition TO somlits_app;
GRANT SELECT, INSERT, UPDATE ON platform.setting_value, platform.code_item, platform.org_unit,
  platform.office, platform.office_coverage TO somlits_app;
GRANT USAGE ON SEQUENCE platform.code_revision TO somlits_app;
