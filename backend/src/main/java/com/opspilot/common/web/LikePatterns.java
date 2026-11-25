package com.opspilot.common.web;

import java.util.Locale;

/**
 * Builds safe "contains" patterns for JPQL "lower(x) like :pattern escape '\'".
 * Values are bind parameters (no SQL injection), but % and _ are LIKE wildcards: unescaped, a search for "%"
 * would match every row.
 */
public final class LikePatterns {

    private LikePatterns() {
    }

    /** "  Sharma " -> "%sharma%"; null/blank -> null (= no filter). */
    public static String contains(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String escaped = q.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
