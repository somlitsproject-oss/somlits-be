package so.molfr.somlits.auth.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/** Random values and hashing. The pepper comes from a vault, never from Git or the database. */
@Component
public class Secrets {
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final SecretKey pepper;
    private final String dummyHash;

    Secrets(@Value("${somlits.auth.pin-pepper}") String pepper) {
        if (pepper.length() < 32) {
            throw new IllegalStateException("somlits.auth.pin-pepper needs 32 characters");
        }
        this.pepper = new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.dummyHash = hashPin("000000");
    }

    public String digits(int length) {
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < length; i++) {
            digits.append(random.nextInt(10));
        }
        return digits.toString();
    }

    public String token() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Keyed hash, so a stolen table alone cannot be brute-forced. */
    public String keyed(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(pepper);
            return Base64.getEncoder().encodeToString(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public String hashPin(String pin) {
        return bcrypt.encode(keyed(pin));
    }

    /** A missing hash costs the same time as a wrong PIN. */
    public boolean pinMatches(String pin, String hash) {
        boolean matches = bcrypt.matches(keyed(pin), hash == null ? dummyHash : hash);
        return matches && hash != null;
    }

    public static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
