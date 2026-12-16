package com.tortoise.ratelimit;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * {@code tortoise.rate-limit.*}
 *
 * @param auth         login and sign-up, per client IP
 * @param registration entering a draw, per logged-in user
 */
@Validated
@ConfigurationProperties("tortoise.rate-limit")
public record RateLimitProperties(boolean enabled, @Valid @NotNull Limit auth, @Valid @NotNull Limit registration) {

    /** {@code capacity} requests per {@code period}, refilled gradually. */
    public record Limit(@Min(1) int capacity, @NotNull Duration period) {
    }
}
