package com.bebone.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApiRateLimiterTest {
    @Test
    void enforcesPerKeyWindowLimit() {
        ApiRateLimiter limiter = new ApiRateLimiter(2);
        assertTrue(limiter.allow("ip:1"));
        assertTrue(limiter.allow("ip:1"));
        assertFalse(limiter.allow("ip:1"));
        assertTrue(limiter.allow("ip:2"));
    }
}
