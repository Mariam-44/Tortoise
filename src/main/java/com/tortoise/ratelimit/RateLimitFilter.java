package com.tortoise.ratelimit;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.tortoise.common.error.ErrorCode;
import com.tortoise.security.ApiErrorWriter;

import io.github.bucket4j.ConsumptionProbe;

/**
 * Limits the endpoints bots hammer:
 * <ul>
 *   <li>{@code POST /auth/login} and {@code /auth/register}: per client IP (slows password guessing and mass sign-ups)</li>
 *   <li>{@code POST /events/{id}/entries}: per logged-in user (or per IP if not logged in)</li>
 * </ul>
 * Over the limit: {@code 429 RATE_LIMITED} with a {@code Retry-After} header.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    // Same matcher type as the rules in SecurityConfig: it compares the decoded path, the way Spring MVC
    // routes requests. Comparing the raw URI would let "/auth/%6Cogin" reach login without being counted.
    private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();
    private static final RequestMatcher AUTH = new OrRequestMatcher(
            PATHS.matcher(HttpMethod.POST, "/auth/login"),
            PATHS.matcher(HttpMethod.POST, "/auth/register"));
    private static final RequestMatcher ENTRIES = PATHS.matcher(HttpMethod.POST, "/events/*/entries");

    private final RateLimiter limiter;
    private final RateLimitProperties properties;
    private final ApiErrorWriter errors;

    public RateLimitFilter(RateLimiter limiter, RateLimitProperties properties, ApiErrorWriter errors) {
        this.limiter = limiter;
        this.properties = properties;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!properties.enabled()) {
            chain.doFilter(request, response);
            return;
        }

        RateLimitProperties.Limit limit;
        String key;
        if (AUTH.matches(request)) {
            limit = properties.auth();
            // The TCP peer address. Forwarded headers replace it only from trusted proxies (see prod profile).
            key = "auth:" + request.getRemoteAddr();
        } else if (ENTRIES.matches(request)) {
            limit = properties.registration();
            key = "entries:" + clientKey(request);
        } else {
            chain.doFilter(request, response);
            return;
        }

        ConsumptionProbe probe = limiter.tryConsume(key, limit);
        response.setHeader("X-RateLimit-Limit", String.valueOf(limit.capacity()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }
        long retryAfterSeconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1);
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        errors.write(request, response, ErrorCode.RATE_LIMITED,
                "Too many requests. Try again in " + retryAfterSeconds + " seconds");
    }

    private static String clientKey(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            return "user:" + jwt.getToken().getSubject();
        }
        return "ip:" + request.getRemoteAddr();
    }
}
