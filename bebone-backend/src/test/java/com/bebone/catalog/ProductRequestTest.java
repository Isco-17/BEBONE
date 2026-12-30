package com.bebone.catalog;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProductRequestTest {
    @Test void rejectsBlankSkuAndName() {
        var validator = Validation.buildDefaultValidatorFactory().getValidator();
        var request = new ProductRequest(" ", " ", null, 1L, 1L);
        assertFalse(validator.validate(request).isEmpty());
    }

    @Test void acceptsValidMinimalRequest() {
        var validator = Validation.buildDefaultValidatorFactory().getValidator();
        var request = new ProductRequest("BEV-001", "Red Wine", null, 1L, 1L);
        assertTrue(validator.validate(request).isEmpty());
    }

    @Test void rejectsNegativeLowStockThreshold() {
        var validator = Validation.buildDefaultValidatorFactory().getValidator();
        var request = new ProductRequest("BEV-001", "Red Wine", null, 1L, 1L,
                null, java.math.BigDecimal.valueOf(-1));
        assertFalse(validator.validate(request).isEmpty());
    }
}
