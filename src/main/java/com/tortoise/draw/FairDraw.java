package com.tortoise.draw;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;

/**
 * The commit-reveal draw, as pure functions with no Spring and no database, so it is easy to test
 * and easy for anyone to re-implement and check.
 *
 * <ol>
 *   <li>At publish time Tortoise picks a random {@code seed} and publishes only
 *       {@code commitment = sha256(seed)}. The organizer can't change the seed later
 *       without the commitment no longer matching.</li>
 *   <li>Every entry's score is {@code sha256(seed + ":" + fanId)}. Lowest score wins.</li>
 *   <li>After the draw the seed is revealed. Any fan can check that
 *       {@code sha256(seed) == commitment} and recompute their own score.</li>
 * </ol>
 * Registration order, speed and retries don't matter: only the seed and the fan id decide the rank.
 */
public final class FairDraw {

    private static final HexFormat HEX = HexFormat.of();
    private static final SecureRandom RANDOM = new SecureRandom();

    private FairDraw() {
    }

    /** 32 random bytes from a cryptographic generator, as 64 hex characters. */
    public static String newSeed() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HEX.formatHex(bytes);
    }

    public static String commitmentOf(String seed) {
        return sha256Hex(seed);
    }

    public static String scoreOf(String seed, String fanId) {
        return sha256Hex(seed + ":" + fanId);
    }

    /** Returns the items sorted from best (rank 1) to worst. The input list is not changed. */
    public static <T> List<T> rank(String seed, List<T> items, Function<T, String> fanIdOf) {
        record Scored<T>(T item, String score, String fanId) {
        }
        return items.stream()
                .map(item -> new Scored<>(item, scoreOf(seed, fanIdOf.apply(item)), fanIdOf.apply(item)))
                .sorted(Comparator.comparing((Scored<T> s) -> s.score()).thenComparing(Scored::fanId))
                .map(Scored::item)
                .toList();
    }

    private static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every JVM ships SHA-256", e);
        }
    }
}
