package com.bebone.security;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {
    @Test void acceptsStrongPassword() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("BeboneWine#2026"));
    }

    @Test void rejectsShortPassword() {
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate("Short1!"));
    }

    @Test void rejectsMissingComplexity() {
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate("alllowercase123"));
    }

    @Test void rejectsWhitespace() {
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate("Strong Pass 1234"));
    }
}
