package com.fayaz.smartbank.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple per-IP rate limit for the public authentication endpoints
 * (login, register, OTP verification, password reset) to slow down bots and brute force.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MS = 60_000L;

    @Value("${smartbank.rate-limit.auth-per-minute:20}")
    private int limitPerMinute;

    private final Map<String, long[]> hits = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.startsWith("/api/auth/") || path.equals("/api/enterprise/knowledge/ask") || path.endsWith("/copilot") || path.equals("/api/public/cancel-hold") || (path.startsWith("/api/transactions/reference/")
                && (path.endsWith("/otp") || path.endsWith("/confirm") || path.endsWith("/cancel"))))
                || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        final long now = System.currentTimeMillis();
        final String ip = clientIp(request);

        long[] entry = hits.compute(ip, (key, current) -> {
            if (current == null || now - current[0] > WINDOW_MS) {
                return new long[] { now, 1 };
            }
            current[1]++;
            return current;
        });

        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(e -> now - e.getValue()[0] > WINDOW_MS);
        }

        if (entry[1] > limitPerMinute) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"message\":\"Too many requests. Please wait a minute and try again.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
