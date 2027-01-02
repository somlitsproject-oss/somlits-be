-- The app account may not create tables, so it asks this function, which can only add approval months.
CREATE FUNCTION approval.ensure_partitions(up_to date) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  m date;
  parent text;
  part text;
  made int := 0;
BEGIN
  IF up_to > (now() + interval '5 years')::date THEN
    RAISE EXCEPTION 'Partitions are made at most 5 years ahead';
  END IF;
  PERFORM pg_advisory_xact_lock(hashtext('approval.partitions'));
  FOREACH parent IN ARRAY ARRAY['request', 'decision', 'history'] LOOP
    m := date_trunc('month', now() AT TIME ZONE 'UTC')::date;
    WHILE m <= up_to LOOP
      part := parent || '_' || to_char(m, 'YYYY_MM');
      IF to_regclass('approval.' || part) IS NULL THEN
        BEGIN
          EXECUTE format('CREATE TABLE approval.%I PARTITION OF approval.%I FOR VALUES FROM (%L) TO (%L)',
            part, parent, m::text || ' 00:00+00', (m + interval '1 month')::date::text || ' 00:00+00');
          made := made + 1;
        EXCEPTION WHEN check_violation THEN
          RAISE WARNING '%_default already holds rows for %; move them first', parent, part;
        END;
      END IF;
      m := (m + interval '1 month')::date;
    END LOOP;
  END LOOP;
  RETURN made;
END $$;
REVOKE ALL ON FUNCTION approval.ensure_partitions(date) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION approval.ensure_partitions(date) TO somlits_app;

CREATE TABLE approval.request_default PARTITION OF approval.request DEFAULT;
CREATE TABLE approval.decision_default PARTITION OF approval.decision DEFAULT;
CREATE TABLE approval.history_default PARTITION OF approval.history DEFAULT;
SELECT approval.ensure_partitions((now() + interval '12 months')::date);
