package com.bebone.inventory;

import java.math.BigDecimal;

public final class QuantityRules {
    private static final int MAX_SCALE = 4;

    private QuantityRules() {}

    public static BigDecimal requirePositive(BigDecimal quantity, String fieldName) {
        requirePrecision(quantity, fieldName);
        if (quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(fieldName + " must be greater than zero");
        }
        return quantity;
    }

    public static BigDecimal requireNonNegative(BigDecimal quantity, String fieldName) {
        requirePrecision(quantity, fieldName);
        if (quantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(fieldName + " must not be negative");
        }
        return quantity;
    }

    public static BigDecimal requireNonZero(BigDecimal quantity, String fieldName) {
        requirePrecision(quantity, fieldName);
        if (quantity.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException(fieldName + " must not be zero");
        }
        return quantity;
    }

    private static void requirePrecision(BigDecimal quantity, String fieldName) {
        if (quantity == null) throw new IllegalArgumentException(fieldName + " is required");
        if (quantity.scale() > MAX_SCALE) {
            throw new IllegalArgumentException(fieldName + " supports at most " + MAX_SCALE + " decimal places");
        }
        if (quantity.abs().compareTo(new BigDecimal("100000000000000")) >= 0) {
            throw new IllegalArgumentException(fieldName + " exceeds the supported range");
        }
    }
}
