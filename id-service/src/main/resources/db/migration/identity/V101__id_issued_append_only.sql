-- An issued number is never edited or removed (FR-UR-18), not even by the table owner.
CREATE FUNCTION identity.refuse_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'Issued numbers are append-only';
END $$;
CREATE TRIGGER no_change BEFORE UPDATE OR DELETE ON identity.id_issued FOR EACH ROW EXECUTE FUNCTION identity.refuse_change();
CREATE TRIGGER no_truncate BEFORE TRUNCATE ON identity.id_issued FOR EACH STATEMENT EXECUTE FUNCTION identity.refuse_change();
