package com.iyg16260.farmasterrae.support;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Generates credential-shaped test values at runtime, so no such literal is ever committed.
 * <p>
 * Every value is random per call. The "valid" shape (upper, lower and digit, 16 alphanumerics)
 * satisfies the application's password complexity policy; every "invalid" shape violates it.
 */
public final class TestCredentials {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();
    private static final String VALID_PREFIX = "Aa1";
    private static final int VALID_LENGTH = 16;
    private static final int TOO_LONG_REPETITIONS = 5;
    private static final int UTF8_HEAVY_REPETITIONS = 37;

    private TestCredentials() {
    }

    /** 16 alphanumerics with at least one uppercase letter, one lowercase letter and one digit. */
    public static String validCredential() {
        return ofLength(VALID_LENGTH);
    }

    /** Valid shape of the requested length (at least 3). */
    public static String ofLength(int length) {
        return VALID_PREFIX + hex(length - VALID_PREFIX.length());
    }

    public static String withoutUppercase() {
        return "a1" + hex(VALID_LENGTH - 2);
    }

    public static String withoutLowercase() {
        return validCredential().toUpperCase(Locale.ROOT);
    }

    public static String withoutDigit() {
        return "Aa" + letters(VALID_LENGTH - 2);
    }

    /** Five characters: shorter than every supported policy minimum. */
    public static String tooShort() {
        return "Ab1cd";
    }

    /** Eighty characters: longer than every supported policy maximum. */
    public static String tooLong() {
        return validCredential().repeat(TOO_LONG_REPETITIONS);
    }

    public static String withControlCharacter() {
        return validCredential() + '\t';
    }

    /** Valid shape whose letters include non-ASCII ones (upper and lower case enye). */
    public static String withUnicodeLetters() {
        return "\u00D1\u00F1" + "1" + hex(VALID_LENGTH - 3);
    }

    /** Valid shape that also contains a space and symbols. */
    public static String withSpacesAndSymbols() {
        return VALID_PREFIX + " !#" + hex(VALID_LENGTH - 6);
    }

    /** Forty characters (within the 64 limit) that take 77 UTF-8 bytes, above the 72-byte BCrypt limit. */
    public static String exceedingUtf8Limit() {
        return VALID_PREFIX + "\u00F1".repeat(UTF8_HEAVY_REPETITIONS);
    }

    /** Random lowercase hexadecimal string of the requested length. */
    public static String secretKeyOfLength(int length) {
        return hex(length);
    }

    public static String accessKeyId() {
        return "test-access-" + hex(8);
    }

    private static String hex(int length) {
        byte[] bytes = new byte[(length + 1) / 2];
        RANDOM.nextBytes(bytes);
        return HEX.formatHex(bytes).substring(0, length);
    }

    private static String letters(int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append((char) ('a' + RANDOM.nextInt(26)));
        }
        return builder.toString();
    }
}
