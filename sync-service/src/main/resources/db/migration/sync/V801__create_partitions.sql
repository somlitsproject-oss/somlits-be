-- The app account may not create or drop tables, so it asks these functions, which only touch content months.
CREATE FUNCTION sync.ensure_partitions(up_to date) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  m date;
  part text;
  made int := 0;
BEGIN
  IF up_to > (now() + interval '5 years')::date THEN
    RAISE EXCEPTION 'Partitions are made at most 5 years ahead';
  END IF;
  PERFORM pg_advisory_xact_lock(hashtext('sync.partitions'));
  m := date_trunc('month', now() AT TIME ZONE 'UTC')::date;
  WHILE m <= up_to LOOP
    part := 'content_' || to_char(m, 'YYYY_MM');
    IF to_regclass('sync.' || part) IS NULL THEN
      BEGIN
        EXECUTE format('CREATE TABLE sync.%I PARTITION OF sync.content FOR VALUES FROM (%L) TO (%L)',
          part, m::text || ' 00:00+00', (m + interval '1 month')::date::text || ' 00:00+00');
        made := made + 1;
      EXCEPTION WHEN check_violation THEN
        RAISE WARNING 'content_default already holds rows for %; move them first', part;
      END;
    END IF;
    m := (m + interval '1 month')::date;
  END LOOP;
  RETURN made;
END $$;

-- Drops months that ended before the given day and have nothing still waiting. Never within 3 months.
CREATE FUNCTION sync.drop_old_content(before date) RETURNS int
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  part record;
  starts date;
  dropped int := 0;
BEGIN
  IF before > (now() - interval '3 months')::date THEN
    RAISE EXCEPTION 'Contents are kept for at least 3 months';
  END IF;
  PERFORM pg_advisory_xact_lock(hashtext('sync.partitions'));
  FOR part IN SELECT c.relname FROM pg_inherits i JOIN pg_class c ON c.oid = i.inhrelid
              WHERE i.inhparent = 'sync.content'::regclass AND c.relname ~ '^content_[0-9]{4}_[0-9]{2}$' LOOP
    starts := to_date(substr(part.relname, 9), 'YYYY_MM');
    IF (starts + interval '1 month')::date <= before AND NOT EXISTS (SELECT 1 FROM sync.queue
         WHERE received_at >= starts::timestamp AT TIME ZONE 'UTC'
           AND received_at < (starts + interval '1 month') AT TIME ZONE 'UTC') THEN
      EXECUTE format('DROP TABLE sync.%I', part.relname);
      dropped := dropped + 1;
    END IF;
  END LOOP;
  RETURN dropped;
END $$;
REVOKE ALL ON FUNCTION sync.ensure_partitions(date), sync.drop_old_content(date) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION sync.ensure_partitions(date), sync.drop_old_content(date) TO somlits_app;

CREATE TABLE sync.content_default PARTITION OF sync.content DEFAULT;
SELECT sync.ensure_partitions((now() + interval '12 months')::date);
