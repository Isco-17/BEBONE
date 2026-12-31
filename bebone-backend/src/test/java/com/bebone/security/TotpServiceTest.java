package com.bebone.security;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class TotpServiceTest {
    private final TotpService totp = new TotpService();
    private static final String RFC_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void matchesRfc6238Sha1SixDigitVectors() {
        assertEquals("287082", totp.codeFor(RFC_SECRET, 59L));
        assertEquals("081804", totp.codeFor(RFC_SECRET, 1111111109L));
        assertEquals("050471", totp.codeFor(RFC_SECRET, 1111111111L));
        assertEquals("005924", totp.codeFor(RFC_SECRET, 1234567890L));
        assertEquals("279037", totp.codeFor(RFC_SECRET, 2000000000L));
    }

    @Test
    void verifyAllowsAdjacentTimeStepAndRejectsInvalidCodes() {
        Instant now = Instant.ofEpochSecond(1111111111L);
        String current = totp.codeFor(RFC_SECRET, now.getEpochSecond());
        String adjacent = totp.codeFor(RFC_SECRET, now.getEpochSecond() + 30);
        assertTrue(totp.verifyCode(RFC_SECRET, current, now));
        assertTrue(totp.verifyCode(RFC_SECRET, adjacent, now));
        assertFalse(totp.verifyCode(RFC_SECRET, "abc", now));
        assertFalse(totp.verifyCode(RFC_SECRET, "000000", Instant.ofEpochSecond(1)));
        assertFalse(totp.verifyCode(null, current, now));
    }

    @Test
    void generatedSecretRoundTripsBase32AndBuildsProvisioningUri() {
        String secret = totp.generateSecret();
        assertTrue(secret.length() >= 32);
        String code = totp.codeFor(secret, Instant.now().getEpochSecond());
        assertTrue(totp.verifyCode(secret, code, Instant.now()));
        String uri = totp.buildOtpAuthUri("BEBONE", "alice", secret);
        assertTrue(uri.startsWith("otpauth://totp/BEBONE:alice?secret=" + secret));
        assertTrue(uri.contains("issuer=BEBONE"));
    }
}
