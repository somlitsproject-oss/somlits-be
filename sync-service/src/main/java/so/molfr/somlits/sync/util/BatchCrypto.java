package so.molfr.somlits.sync.util;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Opens batches the tablet encrypted to SOMLITS: an AES-256-GCM key wrapped with RSA-OAEP (SHA-256). */
@Component
public class BatchCrypto {
    private final PrivateKey privateKey;
    private final String publicKey;

    public BatchCrypto(@Value("${somlits.sync.batch-private-key}") String base64) throws GeneralSecurityException {
        KeyFactory rsa = KeyFactory.getInstance("RSA");
        privateKey = rsa.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        RSAPrivateCrtKey parts = (RSAPrivateCrtKey) privateKey;
        publicKey = Base64.getEncoder().encodeToString(rsa.generatePublic(
                new RSAPublicKeySpec(parts.getModulus(), parts.getPublicExponent())).getEncoded());
    }

    /** Given to a tablet when it registers, to encrypt its batches with. */
    public String publicKey() {
        return publicKey;
    }

    public byte[] open(String wrappedKey, String iv, String data) throws GeneralSecurityException {
        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.DECRYPT_MODE, privateKey, new OAEPParameterSpec("SHA-256", "MGF1",
                MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        Base64.Decoder base64 = Base64.getDecoder();
        SecretKeySpec aesKey = new SecretKeySpec(rsa.doFinal(base64.decode(wrappedKey)), "AES");
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(128, base64.decode(iv)));
        return aes.doFinal(base64.decode(data));
    }
}
