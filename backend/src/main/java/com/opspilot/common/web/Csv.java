package com.opspilot.common.web;

import java.io.IOException;
import java.io.Writer;
import java.util.List;

/**
 * Minimal RFC 4180 CSV writer for exports (D-077).
 * - Fields with a comma, quote or line break are quoted, quotes doubled.
 * - "CSV injection": a cell starting with = + - @ (or tab / carriage return) is run as a formula by Excel. A customer
 *   could type "=HYPERLINK(...)" as their name, so such cells get a leading apostrophe and are shown as text.
 */
public final class Csv {

    /** Makes Excel read the file as UTF-8 (otherwise names like "Café" or "₹" come out garbled). */
    public static final String BOM = "﻿";

    private Csv() {
    }

    public static void row(Writer out, List<?> cells) throws IOException {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.write(',');
            }
            out.write(cell(cells.get(i)));
        }
        out.write("\r\n");
    }

    static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String s = value instanceof java.math.BigDecimal b ? b.toPlainString() : value.toString();
        if (!s.isEmpty() && !(value instanceof Number) && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
            s = '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }
}
