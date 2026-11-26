import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

public class CryptoUtils {
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;   // 96-bit IV (NIST recommended)
    private static final int GCM_TAG_LENGTH = 128;  // 128-bit auth tag
    private static final int AES_KEY_BYTES = 16;    // AES-128
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    // Derives a 128-bit AES key from a secret string via SHA-256
    private static SecretKeySpec getKey(String secret) throws GeneralSecurityException {
        Objects.requireNonNull(secret, "secretKey must not be null");
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] hash = sha.digest(secret.getBytes(StandardCharsets.UTF_8));
        byte[] keyBytes = Arrays.copyOf(hash, AES_KEY_BYTES);
        return new SecretKeySpec(keyBytes, "AES");
    }

    public static String encrypt(String plainText, String secretKey) throws GeneralSecurityException {
        Objects.requireNonNull(plainText, "plainText must not be null");
        byte[] iv = new byte[GCM_IV_LENGTH];
        SECURE_RANDOM.nextBytes(iv);

        Cipher cipher = Cipher.getInstance(ALGORITHM);
        GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
        cipher.init(Cipher.ENCRYPT_MODE, getKey(secretKey), spec);

        byte[] encryptedBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

        // Prepend IV to ciphertext: [IV (12 bytes) | ciphertext + auth tag]
        byte[] combined = new byte[iv.length + encryptedBytes.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(encryptedBytes, 0, combined, iv.length, encryptedBytes.length);

        return Base64.getEncoder().encodeToString(combined);
    }

    public static String decrypt(String encryptedText, String secretKey) throws GeneralSecurityException {
        Objects.requireNonNull(encryptedText, "encryptedText must not be null");
        byte[] combined = Base64.getDecoder().decode(encryptedText);
        if (combined.length < GCM_IV_LENGTH + 16) {
            throw new IllegalArgumentException("Invalid encrypted payload");
        }

        // Extract IV from the first 12 bytes
        byte[] iv = new byte[GCM_IV_LENGTH];
        System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH);

        // Extract ciphertext + auth tag
        byte[] ciphertext = new byte[combined.length - GCM_IV_LENGTH];
        System.arraycopy(combined, GCM_IV_LENGTH, ciphertext, 0, ciphertext.length);

        Cipher cipher = Cipher.getInstance(ALGORITHM);
        GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
        cipher.init(Cipher.DECRYPT_MODE, getKey(secretKey), spec);

        byte[] decryptedBytes = cipher.doFinal(ciphertext);
        return new String(decryptedBytes, StandardCharsets.UTF_8);
    }
}
