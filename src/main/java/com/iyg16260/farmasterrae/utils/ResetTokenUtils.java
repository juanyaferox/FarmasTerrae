package com.iyg16260.farmasterrae.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Password reset links carry a random 256-bit value; only its SHA-256 digest is ever stored.
 */
public final class ResetTokenUtils {

    /** How long a reset link stays usable after it is issued. */
    public static final Duration LINK_LIFETIME = Duration.ofMinutes(30);

    private static final int RANDOM_BYTES = 32;
    private static final String DIGEST_ALGORITHM = "SHA-256";
    private static final SecureRandom RANDOM = new SecureRandom();

    private ResetTokenUtils() {
    }

    /** @return 32 random bytes encoded as URL-safe Base64 without padding */
    public static String generateRawToken() {
        byte[] bytes = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** @return the lowercase hexadecimal SHA-256 digest of the raw value */
    public static String hashToken(String rawToken) {
        return HexFormat.of().formatHex(sha256().digest(rawToken.getBytes(StandardCharsets.UTF_8)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance(DIGEST_ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(DIGEST_ALGORITHM + " is not available", e);
        }
    }
}
