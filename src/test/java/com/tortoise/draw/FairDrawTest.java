package com.tortoise.draw;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** Plain unit tests of the draw algorithm: no Spring, no database. */
class FairDrawTest {

    private static final List<String> FANS = IntStream.rangeClosed(1, 10).mapToObj(i -> "fan-" + i).toList();

    @Test
    void theCommitmentIsTheSha256OfTheSeed() {
        String seed = "a".repeat(64);
        // Known value, so anyone can check it with any SHA-256 tool: echo -n aaaa...a | sha256sum
        assertThat(FairDraw.commitmentOf(seed))
                .isEqualTo("ffe054fe7ae0cb6dc65c3af9b61d5209f439851db43d0ba5997337df154668eb");
    }

    @Test
    void newSeedsAre64HexCharactersAndNeverRepeat() {
        String a = FairDraw.newSeed();
        String b = FairDraw.newSeed();
        assertThat(a).matches("[0-9a-f]{64}");
        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void theSameSeedAlwaysGivesTheSameRanking() {
        String seed = FairDraw.newSeed();
        assertThat(FairDraw.rank(seed, FANS, Function.identity()))
                .isEqualTo(FairDraw.rank(seed, FANS, Function.identity()));
    }

    @Test
    void registrationOrderDoesNotMatter() {
        String seed = FairDraw.newSeed();
        List<String> shuffled = new ArrayList<>(FANS);
        Collections.shuffle(shuffled);

        assertThat(FairDraw.rank(seed, shuffled, Function.identity()))
                .isEqualTo(FairDraw.rank(seed, FANS, Function.identity()));
    }

    @Test
    void everyFanHasAboutTheSameChanceOfRankOne() {
        Map<String, Integer> firstPlaces = new HashMap<>();
        int draws = 5_000;
        for (int i = 0; i < draws; i++) {
            String winner = FairDraw.rank(FairDraw.newSeed(), FANS, Function.identity()).getFirst();
            firstPlaces.merge(winner, 1, Integer::sum);
        }
        // Expected 500 each. Bounds are wide enough that a fair draw fails this about never.
        assertThat(firstPlaces).hasSize(FANS.size());
        assertThat(firstPlaces.values()).allSatisfy(count -> assertThat(count).isBetween(380, 620));
    }
}
