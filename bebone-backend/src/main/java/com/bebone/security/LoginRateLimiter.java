package com.bebone.security;

import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LoginRateLimiter {
    private final Map<String, Window> attempts = new ConcurrentHashMap<>();
    private final int maxAttempts;

    public LoginRateLimiter(@org.springframework.beans.factory.annotation.Value(
            "${bebone.security.login-rate-limit-per-minute:10}") int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public boolean allow(String key) {
        Instant now = Instant.now();
        attempts.entrySet().removeIf(e -> Duration.between(e.getValue().start, now).toMinutes() >= 1);
        Window window = attempts.computeIfAbsent(key, k -> new Window(now));
        synchronized (window) {
            if (Duration.between(window.start, now).toMinutes() >= 1) {
                window.start = now;
                window.count = 0;
            }
            if (window.count >= maxAttempts) return false;
            window.count++;
            return true;
        }
    }

    public void reset(String key) {
        attempts.remove(key);
    }

    private static class Window {
        Instant start;
        int count;
        Window(Instant start) { this.start = start; }
    }
}
