package com.hotelmanagement.model.value;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Immutable monetary amount with exact decimal arithmetic (ADR-0005, NFR-03 money rule).
 * Always scale 2, rounded HALF_UP. Never use double for money.
 */
public final class Money implements Comparable<Money> {

    public static final Money ZERO = new Money(BigDecimal.ZERO);

    private final BigDecimal amount;

    private Money(BigDecimal amount) {
        this.amount = amount.setScale(2, RoundingMode.HALF_UP);
    }

    public static Money of(BigDecimal value) {
        Objects.requireNonNull(value, "amount");
        return new Money(value);
    }

    public static Money of(String value) {
        Objects.requireNonNull(value, "amount");
        return new Money(new BigDecimal(value.trim()));
    }

    public static Money of(long wholeUnits) {
        return new Money(BigDecimal.valueOf(wholeUnits));
    }

    public BigDecimal toBigDecimal() {
        return amount;
    }

    public Money add(Money other) {
        return new Money(amount.add(other.amount));
    }

    public Money subtract(Money other) {
        return new Money(amount.subtract(other.amount));
    }

    public Money multiply(long factor) {
        return new Money(amount.multiply(BigDecimal.valueOf(factor)));
    }

    /** Percentage of this amount, e.g. percent(10) for 10%. */
    public Money percent(BigDecimal percent) {
        return new Money(amount.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    @Override
    public int compareTo(Money other) {
        return amount.compareTo(other.amount);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Money m && m.amount.compareTo(amount) == 0;
    }

    @Override
    public int hashCode() {
        return amount.hashCode();
    }

    /** Plain number with two decimals, for storage and CSV. */
    @Override
    public String toString() {
        return amount.toPlainString();
    }

    /** Human format with thousands separators, for screens and PDFs. */
    public String format() {
        return String.format("%,.2f", amount);
    }
}
