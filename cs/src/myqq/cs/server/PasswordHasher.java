package myqq.cs.server;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Salted PBKDF2 password hashing. The stored format is
 * {@code pbkdf2-sha1$iterations$base64Salt$base64Hash}.
 *
 * <p>PBKDF2WithHmacSHA1 is used deliberately because it is available in every
 * Oracle/OpenJDK 8 runtime; a single SHA-1 here is the PRF inside PBKDF2, not a
 * bare password hash. The original report stored plaintext LoginPwd, which is
 * unsafe; our report explains the deliberate upgrade.</p>
 */
public final class PasswordHasher {
    private static final String PREFIX = "pbkdf2-sha1";
    private static final String ALGORITHM = "PBKDF2WithHmacSHA1";
    private static final int ITERATIONS = 120000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private final SecureRandom random = new SecureRandom();

    public String hash(String password) {
        if (password == null) {
            throw new IllegalArgumentException("密码不能为空");
        }
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] derived = derive(password, salt, ITERATIONS, HASH_BITS);
        Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
        return PREFIX + "$" + ITERATIONS + "$" + encoder.encodeToString(salt) + "$" + encoder.encodeToString(derived);
    }

    public boolean verify(String password, String stored) {
        if (password == null || stored == null) {
            return false;
        }
        try {
            String[] parts = stored.split("\\$");
            if (parts.length != 4 || !PREFIX.equals(parts[0])) {
                return false;
            }
            int iterations;
            Base64.Decoder decoder = Base64.getDecoder();
            byte[] salt;
            byte[] expected;
            try {
                iterations = Integer.parseInt(parts[1]);
                salt = decoder.decode(parts[2]);
                expected = decoder.decode(parts[3]);
            } catch (RuntimeException e) {
                return false;
            }
            if (iterations < 1000 || iterations > 10000000 || salt.length < 8 || expected.length < 16) {
                return false;
            }
            byte[] actual = derive(password, salt, iterations, expected.length * 8);
            return MessageDigest.isEqual(expected, actual);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static byte[] derive(String password, byte[] salt, int iterations, int bits) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, bits);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("当前 JDK 不支持 " + ALGORITHM + "，请使用 Oracle/OpenJDK 8 或更高版本", e);
        } finally {
            spec.clearPassword();
        }
    }
}
