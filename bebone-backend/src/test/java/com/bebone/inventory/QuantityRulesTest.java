package com.bebone.inventory;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class QuantityRulesTest {
    @Test
    void requirePositiveRejectsNullZeroNegativeAndExcessPrecision() {
        assertEquals(new BigDecimal("10.5000"), QuantityRules.requirePositive(new BigDecimal("10.5000"), "quantity"));
        assertThrows(IllegalArgumentException.class, () -> QuantityRules.requirePositive(null, "quantity"));
        assertThrows(IllegalArgumentException.class, () -> QuantityRules.requirePositive(BigDecimal.ZERO, "quantity"));
        assertThrows(IllegalArgumentException.class, () -> QuantityRules.requirePositive(new BigDecimal("-1"), "quantity"));
        assertThrows(IllegalArgumentException.class, () -> QuantityRules.requirePositive(new BigDecimal("1.12345"), "quantity"));
        assertThrows(IllegalArgumentException.class,
                () -> QuantityRules.requirePositive(new BigDecimal("100000000000000"), "quantity"));
    }

    @Test
    void requireNonNegativeAndNonZeroEnforceBoundaryRules() {
        assertEquals(BigDecimal.ZERO, QuantityRules.requireNonNegative(BigDecimal.ZERO, "counted"));
        assertThrows(IllegalArgumentException.class,
                () -> QuantityRules.requireNonNegative(new BigDecimal("-0.0001"), "counted"));
        assertEquals(new BigDecimal("-3.25"), QuantityRules.requireNonZero(new BigDecimal("-3.25"), "delta"));
        assertThrows(IllegalArgumentException.class, () -> QuantityRules.requireNonZero(BigDecimal.ZERO, "delta"));
    }
}
