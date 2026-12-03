package com.iyg16260.farmasterrae.utils;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Shared password policy for registration, recovery, changes and the bootstrap administrator:
 * 12-64 characters (at most 72 UTF-8 bytes, the BCrypt limit), with at least one uppercase letter,
 * one lowercase letter and one digit. Symbols, spaces and non-ASCII letters are allowed; control
 * characters are not.
 */
public final class PasswordUtils {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 64;
    public static final int MAX_UTF8_BYTES = 72;

    private PasswordUtils() {
    }

    public static boolean isValidPassword(String candidate) {
        return candidate != null && hasAllowedLength(candidate) && hasRequiredCharacterMix(candidate);
    }

    /** Bean Validation helper: blank values are reported by {@code @NotBlank} instead. */
    public static boolean isBlankOrValid(String candidate) {
        return isBlank(candidate) || isValidPassword(candidate);
    }

    public static boolean matchesConfirmation(String candidate, String confirmation) {
        return candidate != null && candidate.equals(confirmation);
    }

    /** Bean Validation helper: blank confirmations are reported by {@code @NotBlank} instead. */
    public static boolean isConfirmationBlankOrMatching(String candidate, String confirmation) {
        return isBlank(confirmation) || matchesConfirmation(candidate, confirmation);
    }

    /**
     * @return the user-facing message of the first rule broken by the pair, or empty when both are valid
     */
    public static Optional<String> findViolation(String candidate, String confirmation) {
        if (!isValidPassword(candidate)) {
            return Optional.of(AuthMessages.POLICY_VIOLATION);
        }
        if (!matchesConfirmation(candidate, confirmation)) {
            return Optional.of(AuthMessages.CONFIRMATION_MISMATCH);
        }
        return Optional.empty();
    }

    private static boolean hasAllowedLength(String candidate) {
        int length = candidate.length();
        return length >= MIN_LENGTH && length <= MAX_LENGTH
                && candidate.getBytes(StandardCharsets.UTF_8).length <= MAX_UTF8_BYTES;
    }

    private static boolean hasRequiredCharacterMix(String candidate) {
        return candidate.codePoints().noneMatch(Character::isISOControl)
                && candidate.codePoints().anyMatch(Character::isUpperCase)
                && candidate.codePoints().anyMatch(Character::isLowerCase)
                && candidate.codePoints().anyMatch(Character::isDigit);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
