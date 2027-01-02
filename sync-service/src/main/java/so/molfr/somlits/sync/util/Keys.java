package so.molfr.somlits.sync.util;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Tablet keys: ECDSA on the P-256 curve, sent as base64 X.509. */
public final class Keys {
    private Keys() {
    }

    /** Null when the text is not a P-256 public key. */
    public static PublicKey tabletKey(String base64) {
        if (base64 == null || base64.length() > 200) {
            return null;
        }
        try {
            byte[] encoded = Base64.getDecoder().decode(base64);
            PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(encoded));
            if (((ECPublicKey) key).getParams().getCurve().getField().getFieldSize() != 256) {
                return null;
            }
            return key;
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return null;
        }
    }

    /** The tablet signs "METHOD path\n" followed by the body exactly as sent. */
    public static boolean signedBy(String publicKey, String signature, String method, String path, byte[] body) {
        PublicKey key = tabletKey(publicKey);
        if (key == null || signature == null) {
            return false;
        }
        try {
            Signature check = Signature.getInstance("SHA256withECDSA");
            check.initVerify(key);
            check.update((method + " " + path + "\n").getBytes(StandardCharsets.UTF_8));
            check.update(body);
            return check.verify(Base64.getDecoder().decode(signature));
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return false;
        }
    }
}
