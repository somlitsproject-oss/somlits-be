-- The app account may not create tables, so it asks this function, which can only add audit months.
CREATE FUNCTION audit.ensure_partitions(up_to date) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  m date := date_trunc('month', now() AT TIME ZONE 'UTC')::date;
  part text;
  made int := 0;
BEGIN
  IF up_to > (now() + interval '5 years')::date THEN
    RAISE EXCEPTION 'Partitions are made at most 5 years ahead';
  END IF;
  PERFORM pg_advisory_xact_lock(hashtext('audit.partitions'));
  WHILE m <= up_to LOOP
    part := 'audit_entry_' || to_char(m, 'YYYY_MM');
    IF to_regclass('audit.' || part) IS NULL THEN
      BEGIN
        EXECUTE format('CREATE TABLE audit.%I PARTITION OF audit.audit_entry FOR VALUES FROM (%L) TO (%L)',
          part, m::text || ' 00:00+00', (m + interval '1 month')::date::text || ' 00:00+00');
        made := made + 1;
      EXCEPTION WHEN check_violation THEN
        RAISE WARNING 'audit_entry_default already holds rows for %; move them first', part;
      END;
    END IF;
    m := (m + interval '1 month')::date;
  END LOOP;
  RETURN made;
END $$;
REVOKE ALL ON FUNCTION audit.ensure_partitions(date) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION audit.ensure_partitions(date) TO somlits_app;
