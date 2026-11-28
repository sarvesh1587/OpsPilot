package com.opspilot.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The rounding rules of OpsPilot invoices, in one place (D-038):
 * line subtotal = round(quantity x unit price), line tax = round(line subtotal x rate / 100), both HALF_UP to 2 decimals;
 * invoice totals are plain sums of the rounded line values, so the lines always add up to the total on paper.
 */
public final class Money {

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Money() {
    }

    public static BigDecimal lineSubtotal(BigDecimal quantity, BigDecimal unitPrice) {
        return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal lineTax(BigDecimal lineSubtotal, BigDecimal taxRate) {
        return lineSubtotal.multiply(taxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }
}
