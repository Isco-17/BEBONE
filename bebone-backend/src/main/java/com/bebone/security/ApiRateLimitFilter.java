package com.bebone.security;

import com.bebone.common.ApiError;
import com.bebone.common.CorrelationIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Map;

@Component
public class ApiRateLimitFilter extends OncePerRequestFilter {
    private final ApiRateLimiter limiter;
    private final ObjectMapper objectMapper;

    public ApiRateLimitFilter(ApiRateLimiter limiter, ObjectMapper objectMapper) {
        this.limiter = limiter;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null || !path.startsWith("/api/")) return true;
        return path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/auth/password/forgot");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = key(request);
        if (!limiter.allow(key)) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getWriter(), new ApiError("TOO_MANY_REQUESTS",
                    "API rate limit exceeded; try again later", Map.of(),
                    MDC.get(CorrelationIdFilter.MDC_KEY), OffsetDateTime.now(java.time.ZoneOffset.UTC)));
            return;
        }
        chain.doFilter(request, response);
    }

    private String key(HttpServletRequest request) {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof BeboneUserDetails details) {
            return "user:" + details.userId();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
        return "ip:" + ip;
    }
}
