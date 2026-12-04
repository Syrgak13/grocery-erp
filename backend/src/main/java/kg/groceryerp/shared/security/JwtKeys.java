package kg.groceryerp.shared.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Ключи HS256 с идентификатором {@code kid} (SECURITY §2.3). Токены подписываются текущим ключом,
 * а принимаются текущим и предыдущим — так ротация ключа не выкидывает вошедших пользователей.
 */
final class JwtKeys {

    static final int MIN_KEY_BYTES = 32;
    private static final Logger log = LoggerFactory.getLogger(JwtKeys.class);

    private final OctetSequenceKey current;
    private final List<OctetSequenceKey> verification;

    private JwtKeys(OctetSequenceKey current, List<OctetSequenceKey> verification) {
        this.current = current;
        this.verification = List.copyOf(verification);
    }

    static JwtKeys from(JwtProperties properties) {
        byte[] currentBytes;
        if (isBlank(properties.currentSecret())) {
            if (!properties.allowEphemeralKey()) {
                throw new IllegalStateException(
                        "grocery.security.jwt.current-secret (JWT_SECRET_CURRENT) is required: base64, at least 256 bits");
            }
            currentBytes = new byte[MIN_KEY_BYTES];
            new SecureRandom().nextBytes(currentBytes);
            log.warn("JWT_SECRET_CURRENT is not set: using an ephemeral key (allowed only in dev and tests)");
        } else {
            currentBytes = decode(properties.currentSecret(), "current-secret");
        }
        OctetSequenceKey current = key(currentBytes);
        List<OctetSequenceKey> verification = new ArrayList<>();
        verification.add(current);
        if (!isBlank(properties.previousSecret())) {
            OctetSequenceKey previous = key(decode(properties.previousSecret(), "previous-secret"));
            if (!previous.getKeyID().equals(current.getKeyID())) {
                verification.add(previous);
            }
        }
        return new JwtKeys(current, verification);
    }

    OctetSequenceKey current() {
        return current;
    }

    List<OctetSequenceKey> verification() {
        return verification;
    }

    private static byte[] decode(String secret, String name) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret.trim().getBytes(StandardCharsets.US_ASCII));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("grocery.security.jwt." + name + " must be base64", e);
        }
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("grocery.security.jwt." + name + " must be at least 256 bits");
        }
        return bytes;
    }

    /** kid — первые 8 байт SHA-256 ключа: по нему видно, каким ключом подписан токен, а ключ не раскрывается. */
    private static OctetSequenceKey key(byte[] secret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(secret);
            String kid = HexFormat.of().formatHex(digest, 0, 8);
            return new OctetSequenceKey.Builder(secret)
                    .keyID(kid)
                    .algorithm(JWSAlgorithm.HS256)
                    .keyUse(KeyUse.SIGNATURE)
                    .build();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
