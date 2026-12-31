package com.bebone.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ApiRateLimiter {
    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final int maxRequests;

    public ApiRateLimiter(@Value("${bebone.security.api-rate-limit-per-minute:2000}") int maxRequests) {
        this.maxRequests = maxRequests;
    }

    public boolean allow(String key) {
        Instant now = Instant.now();
        windows.entrySet().removeIf(e -> Duration.between(e.getValue().start, now).toMinutes() >= 1);
        Window window = windows.computeIfAbsent(key, k -> new Window(now));
        synchronized (window) {
            if (Duration.between(window.start, now).toMinutes() >= 1) {
                window.start = now;
                window.count = 0;
            }
            if (window.count >= maxRequests) return false;
            window.count++;
            return true;
        }
    }

    private static class Window {
        Instant start;
        int count;
        Window(Instant start) { this.start = start; }
    }
}
