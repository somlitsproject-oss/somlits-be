package so.molfr.somlits.audit.svc.domain;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * Format version 1. Each field is "length:utf8"; a missing field is "-", so it differs from an
 * empty one and ("ab","c") differs from ("a","bc"). Never change this: old hashes must rebuild.
 */
public final class ChainHash {
    public static final int VERSION = 1;

    private ChainHash() {}

    public static byte[] of(byte[] previous, List<String> fields) {
        var out = new ByteArrayOutputStream();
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
            return MessageDigest.getInstance("SHA-256").digest(out.toByteArray());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
