package so.molfr.somlits.audit.svc.domain;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Format version 2: HMAC-SHA256 with a secret key, so the chain cannot be rebuilt from the database alone.
 * (Version 1 had no key and was dropped before any live data.) Each field is "length:utf8"; a missing field is "-", so it differs from an
 * empty one and ("ab","c") differs from ("a","bc"). Never change this: old hashes must rebuild.
 */
public final class ChainHash {
    public static final int VERSION = 2;

    private ChainHash() {}

    public static byte[] of(byte[] key, byte[] previous, List<String> fields) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(previous);
        for (String f : fields) {
            if (f == null) {
                out.write('-');
                continue;
            }
            byte[] b = f.getBytes(StandardCharsets.UTF_8);
            out.writeBytes((b.length + ":").getBytes(StandardCharsets.US_ASCII));
            out.writeBytes(b);
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(out.toByteArray());
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }
}
