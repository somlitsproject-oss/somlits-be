INSERT INTO approval.approval_type VALUES ('A3', 'Staff account and role', 'auth', 2, false, 1, true);
INSERT INTO approval.type_choice VALUES
  ('A3', 'APPROVE', 'APPROVED', false), ('A3', 'RETURN', 'RETURNED', true), ('A3', 'REJECT', 'REJECTED', true);
-- MOLFR_ADM is the Director General's office (decision D11).
INSERT INTO approval.route VALUES
  ('A3', 'PRIMARY', 'R21', 'NATIONAL', NULL), ('A3', 'SECONDARY', 'R21', 'NATIONAL', NULL),
  ('A3', 'ADMIN', 'MOLFR_ADM', 'NATIONAL', NULL);
