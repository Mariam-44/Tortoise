package com.tortoise.ratelimit;

import java.time.Clock;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;

/**
 * Token buckets (Bucket4j), one per client key. A bucket holds {@code capacity} tokens and refills
 * at capacity/period; each request takes one. Buckets live in a bounded Caffeine cache, so millions
 * of different IPs can't exhaust memory, and idle buckets are dropped.
 * <p>
 * Buckets are per app instance. With several instances behind a load balancer, move them to Redis
 * (Bucket4j supports it) so all instances share one count.
 */
@Component
public class RateLimiter {

    private static final long MAX_TRACKED_CLIENTS = 100_000;

    private final Cache<String, Bucket> buckets;
    private final TimeMeter time;

    public RateLimiter(Clock clock) {
        this.buckets = Caffeine.newBuilder()
                .maximumSize(MAX_TRACKED_CLIENTS)
                .expireAfterAccess(Duration.ofHours(1))
                .build();
        // Bucket4j reads time from the app Clock, so tests can move time to check refills.
        this.time = new TimeMeter() {
            @Override
            public long currentTimeNanos() {
                return clock.millis() * 1_000_000L;
            }

            @Override
            public boolean isWallClockBased() {
                return true;
            }
        };
    }

    public ConsumptionProbe tryConsume(String key, RateLimitProperties.Limit limit) {
        Bucket bucket = buckets.get(key, k -> Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(limit.capacity())
                        .refillGreedy(limit.capacity(), limit.period())
                        .build())
                .withCustomTimePrecision(time)
                .build());
        return bucket.tryConsumeAndReturnRemaining(1);
    }

    /** Forget every bucket. Used between tests. */
    public void reset() {
        buckets.invalidateAll();
    }
}
