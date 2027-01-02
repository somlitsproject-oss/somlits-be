package so.molfr.somlits.test;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/** A real PostgreSQL 16, one per running service. The service signs in as somlits_app, migrations as postgres. */
public final class TestDatabase {
    // Local development and tests only. Production has its own pair, kept in a vault.
    private static final String DEV_PUBLIC_KEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAu9ULUaO6OaB2amzFi7Sm/0uOQirAhgM+ak1Lrn+6NMU5BJzS0OU6AUecnwR+HL4+TyBKa8deWbTc/qloUi0+DgDNQKcjQZeqH9F+y7tlU2DqZAe2p7u+fRdHj2qRFcl243YXehVDIahW8I4bmKD0NP0fn+vpEHuUlP1/mfAhSVR5h4d3dhS3gApybL+MBZYGk6vEVPJuHBDSxHRKGcisPjxRkraPa/YsownS64uBNwDZSL3n3avn9tdUrwayMYeJTGrrBZqb2yu+Nm3QCR+grj3sXBFSzKO61I1IxU1hc07a+ilPzVDi+haqQzbc01krjI7W8eVtiQ5cY12rFbdZtwIDAQAB";
    private static final String DEV_PRIVATE_KEY = "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC71QtRo7o5oHZqbMWLtKb/S45CKsCGAz5qTUuuf7o0xTkEnNLQ5ToBR5yfBH4cvj5PIEprx15ZtNz+qWhSLT4OAM1ApyNBl6of0X7Lu2VTYOpkB7anu759F0ePapEVyXbjdhd6FUMhqFbwjhuYoPQ0/R+f6+kQe5SU/X+Z8CFJVHmHh3d2FLeACnJsv4wFlgaTq8RU8m4cENLEdEoZyKw+PFGSto9r9iyjCdLri4E3ANlIvefdq+f211SvBrIxh4lMausFmpvbK742bdAJH6CuPexcEVLMo7rUjUjFTWFzTtr6KU/NUOL6FqpDNtzTWSuMjtbx5W2JDlxjXasVt1m3AgMBAAECggEAOueKd61RYu4UBLcc0n2yW2CN+ekfXEebJModwFkVA6SQB4bIxDMG2EzlbKcDh68Pqk/Vluw8hgRmw8RLz22ZxtlwhOSFdXYDJ5xS18Bqe9XqW7lhikOh7ufEjNDeNAdsrdOkdChD18PLk//03o4nV5DEAKqCeiVPSNQg1p1MSwrVMXmRYoq1gEc+VMO70cBCR0fPJGgpwimQqb90L4gp2uAt7fHkeI1fX6TJttsPLPLJfOnpvOmU0taHgt6wQJG3dHLLFOPpT/9xPWtyKtIvQ9r6+htKjY6A6ofvWW4qJgc3j8y7eRFJHaFE+FdfBncHEuI8galDctJX86MzMCtPYQKBgQDxRzY6NPYOIjFnL7V6JoFhMULS7Qhp9we/Gnpsyvz8PKLWZ45uaHEV8JtjPFC+9qnskWbW9dCiabotxbwFHOspqhvJzp4vjeIrpyKhKuWkszaYHo1rMP8DfY6vdSeGKjsxIlGccGclXanaKtzaG2hns55X6wVNVdEMRkH4iJqUIQKBgQDHSwBSPCepEvQiVnrOonaHyE+D5apG+qATYTtqHaJSp6x3YvyA0axc8R61MWC8iLJFVmJy55p6tssM/3+DNO8uHQ8X85friKyJtidfC0//wRSoskxpY1EuVKYAYyr5mDEx/gD54nGAZCz02Er4xkbNwD96/6doDQ1irFlmZCay1wKBgC7xiwRyL3l6f6Ay8R0uBrgxTG4bfiqXzKMK9MzcBbLR3WDXzyd+HJqHMMRzBMbS2SbU92xVcV1YMsgbE8Tu5nY5yaRPFgnskheqMhuna/zKfZHFSACWDNfSAwPySFlbOB8MLVLBr9/eRGDVPBkXgg3DLcivSl3Ml5rKxKUlduXhAoGAC02YrhFVWoSFrjDjdDbIrDjTMbLj7nSmgZLhMMqPe0qhQIAvvAqoUPkn+bTcPLUwDziwCr5SB6W4bHtNOx7UdfQV+BDLzAMLbiATqZNVrTbBOjQqm0uTviH07E6zkEZue9xhJ8sNDvAfkJ932RY9y8ucjhhT4VXkLXWC+IiznS8CgYEAi6Kpwr0gJRGY9yMYopKqjnDbmhtwrI7/lXYxUHuwDqOy+4o9s/C3sPCuFRdYdcU59/qWY/2ugHRa5sqXluHt02EwHFP+AQEvml86cNkwszwUESy8nDQ0Lfrw/bSv8qR+P+1VQFC/RjHlE4/h6e6UkjMpVXLkek0fDzGTMWSabuE=";

    private static EmbeddedPostgres postgres;

    private TestDatabase() {}

    public static synchronized Map<String, String> properties() {
        if (postgres == null) {
            try {
                postgres = EmbeddedPostgres.builder()
                        .setLocaleConfig("encoding", "UTF8").setLocaleConfig("locale", "C").start();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            admin().execute("CREATE ROLE somlits_app LOGIN PASSWORD 'local-only'");
        }
        // Without this the address says user=postgres, which wins over the login below, and the
        // service under test would run as the superuser with every permission.
        String url = postgres.getJdbcUrl("postgres", "postgres");
        url = url.substring(0, url.indexOf('?'));
        return Map.of(
                "SOMLITS_DB_URL", url,
                "SOMLITS_DB_USER", "somlits_app", "SOMLITS_DB_PASSWORD", "local-only",
                "SOMLITS_DB_OWNER", "postgres", "SOMLITS_DB_OWNER_PASSWORD", "postgres",
                "SOMLITS_TOKEN_PUBLIC_KEY", DEV_PUBLIC_KEY, "SOMLITS_TOKEN_PRIVATE_KEY", DEV_PRIVATE_KEY,
                "SOMLITS_PIN_PEPPER", "local-only-pin-pepper-not-for-production-x",
                "SOMLITS_INTERNAL_KEY", "local-only-internal-key-not-for-production",
                "SOMLITS_AUDIT_CHAIN_KEY", "local-only-audit-chain-key-not-for-production");
    }

    public static JdbcTemplate admin() {
        return new JdbcTemplate(postgres.getPostgresDatabase());
    }
}
