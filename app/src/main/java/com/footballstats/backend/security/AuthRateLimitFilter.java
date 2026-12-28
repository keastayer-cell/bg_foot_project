package com.footballstats.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private final ObjectMapper objectMapper;
    private final java.time.Clock clock;
    private final java.util.concurrent.atomic.AtomicReference<Instant> nextCleanup =
        new java.util.concurrent.atomic.AtomicReference<>(Instant.EPOCH);
    private final ConcurrentHashMap<String, CounterWindow> counters = new ConcurrentHashMap<>();

    private final ClientAddress clientAddress;

    @org.springframework.beans.factory.annotation.Autowired
    public AuthRateLimitFilter(ObjectMapper objectMapper, ClientAddress clientAddress) {
        this(objectMapper, clientAddress, java.time.Clock.systemUTC());
    }

    AuthRateLimitFilter(ObjectMapper objectMapper, ClientAddress clientAddress, java.time.Clock clock) {
        this.clock = clock;
        this.clientAddress = clientAddress;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        RateLimitRule rule = resolveRule(request.getRequestURI());
        if (rule == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = clientAddress.resolve(request);
        String key = rule.keyPrefix() + ':' + clientIp;
        Instant now = clock.instant();
        cleanupExpired(now);
        CounterWindow window = counters.compute(key, (ignored, current) -> advanceWindow(current, now, rule.window(), rule.limit()));

        if (window.count() > rule.limit()) {
            response.setStatus(429);
            response.setContentType("application/json;charset=UTF-8");
            objectMapper.writeValue(response.getWriter(), Map.of(
                "error", "Слишком много запросов. Повторите попытку позже.",
                "code", "RATE_LIMIT_EXCEEDED"
            ));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private RateLimitRule resolveRule(String path) {
        if ("/api/auth/login".equals(path)) {
            return new RateLimitRule("auth-login", 10, Duration.ofMinutes(1));
        }
        if ("/api/auth/register".equals(path)) {
            return new RateLimitRule("auth-register", 5, Duration.ofMinutes(10));
        }
        if ("/api/auth/refresh".equals(path)) {
            return new RateLimitRule("auth-refresh", 30, Duration.ofMinutes(5));
        }
        if ("/api/auth/password-reset/complete".equals(path)) {
            return new RateLimitRule("auth-reset-complete", 10, Duration.ofMinutes(10));
        }
        if ("/api/auth/password-reset/request".equals(path)) {
            return new RateLimitRule("auth-reset-request", 5, Duration.ofMinutes(10));
        }
        if ("/api/auth/guest".equals(path)) {
            return new RateLimitRule("auth-guest", 20, Duration.ofMinutes(5));
        }
        return null;
    }

    private CounterWindow advanceWindow(CounterWindow current, Instant now, Duration ttl, int limit) {
        if (current == null || !now.isBefore(current.expiresAt())) {
            return new CounterWindow(1, now.plus(ttl));
        }
        return new CounterWindow(Math.min(current.count() + 1, limit + 1), current.expiresAt());
    }

    private void cleanupExpired(Instant now) {
        Instant due = nextCleanup.get();
        if (counters.size() < 512 || now.isBefore(due) || !nextCleanup.compareAndSet(due, now.plusSeconds(30))) {
            return;
        }
        counters.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt()));
    }

    private record RateLimitRule(String keyPrefix, int limit, Duration window) {
    }

    private record CounterWindow(int count, Instant expiresAt) {
    }
}
