package com.opspilot.common.web;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses what people type for a reference: "SR-000042", "sr-42" or "42" -> 42. */
public final class References {

    private References() {
    }

    /** @return the number, or -1 (matches nothing) when q isn't a reference with this prefix */
    public static long number(String q, String prefix) {
        if (q == null) {
            return -1;
        }
        Pattern pattern = Pattern.compile("^(?:" + Pattern.quote(prefix) + "-)?0*(\\d{1,12})$", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(q.trim());
        return matcher.matches() ? Long.parseLong(matcher.group(1)) : -1;
    }
}
