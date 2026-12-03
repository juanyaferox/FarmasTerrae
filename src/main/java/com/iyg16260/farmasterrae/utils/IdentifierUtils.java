package com.iyg16260.farmasterrae.utils;

import java.util.Locale;

/** Canonical form of usernames and email addresses used for storage and look-ups. */
public final class IdentifierUtils {

    private IdentifierUtils() {
    }

    /**
     * @return the trimmed, lower-cased value, or an empty string for {@code null}
     */
    public static String normalizeIdentifier(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
