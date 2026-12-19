package com.techtide.stay.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.filter.OncePerRequestFilter;

/** Per-IP, in-memory token-bucket rate limiting for login, hold and search endpoints. */
public class RateLimitFilter extends OncePerRequestFilter {
    private static final int MAX_TRACKED_KEYS = 100_000;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final boolean enabled;
    private final int login;
    private final int hold;
    private final int search;

    /**
     * @param enabled whether limiting is active
     * @param login   allowed login/register calls per minute per IP
     * @param hold    allowed hold calls per minute per IP
     * @param search  allowed availability searches per minute per IP
     */
    public RateLimitFilter(boolean enabled, int login, int hold, int search) {
        this.enabled = enabled;
        this.login = login;
        this.hold = hold;
        this.search = search;
    }

    /**
     * Consumes one token for limited endpoints and answers 429 when the bucket is empty.
     *
     * @param request  current request
     * @param response current response
     * @param chain    remaining filters
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        String group = null;
        int limit = 0;
        if (path.equals("/api/auth/login") || path.equals("/api/auth/register")) {
            group = "login"; limit = login;
        } else if (path.startsWith("/api/public/widget/") && path.endsWith("/bookings/hold")) {
            group = "hold"; limit = hold;
        } else if (path.startsWith("/api/public/widget/") && path.endsWith("/availability")) {
            group = "search"; limit = search;
        }
        if (enabled && group != null && !"OPTIONS".equalsIgnoreCase(request.getMethod())) {
            if (buckets.size() > MAX_TRACKED_KEYS) {
                buckets.clear();
            }
            int capacity = limit;
            Bucket bucket = buckets.computeIfAbsent(group + ':' + request.getRemoteAddr(), k -> Bucket.builder()
                    .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, Duration.ofMinutes(1)).build())
                    .build());
            if (!bucket.tryConsume(1)) {
                response.setHeader("Retry-After", "60");
                response.sendError(429, "Too many requests");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
