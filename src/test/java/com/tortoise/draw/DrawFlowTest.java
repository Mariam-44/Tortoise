package com.tortoise.draw;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.ErrorCode;
import com.tortoise.draw.dto.DrawResponse;
import com.tortoise.entry.EntryService;
import com.tortoise.entry.EntryStatus;
import com.tortoise.entry.dto.EntryResponse;
import com.tortoise.event.EventService;
import com.tortoise.event.EventStatus;
import com.tortoise.support.IntegrationTest;

/** The whole story of one event: publish, register, draw, confirm, expire, promote from the waitlist. */
class DrawFlowTest extends IntegrationTest {

    private static final int SEATS = 3;
    private static final List<String> FANS = IntStream.rangeClosed(1, 10).mapToObj(i -> "fan-" + i).toList();

    @Autowired
    EventService events;

    @Autowired
    EntryService entries;

    @Autowired
    DrawService draws;

    private Long eventId;

    @BeforeEach
    void publishedEvent() {
        eventId = events.create(eventRequest("Al Ahly vs Zamalek", SEATS), organizer).id();
        events.publish(eventId, organizer);
    }

    @Test
    void registeringBeforeTheWindowOpensIsRejected() {
        assertCode(() -> entries.register(eventId, "fan-1"), ErrorCode.REGISTRATION_CLOSED);
    }

    @Test
    void oneEntryPerPerson() {
        clock.set(OPENS);
        entries.register(eventId, "fan-1");

        assertCode(() -> entries.register(eventId, "fan-1"), ErrorCode.ALREADY_REGISTERED);
    }

    @Test
    void theDrawWaitsForRegistrationToClose() {
        registerEveryone();

        assertCode(() -> draws.draw(eventId, organizer), ErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void theDrawPicksExactlyTheSeatCountAndAnyoneCanReproduceIt() {
        registerEveryone();
        clock.set(CLOSES);

        DrawResponse result = draws.draw(eventId, organizer);

        assertThat(result.eventStatus()).isEqualTo(EventStatus.DRAWN);
        assertThat(result.entriesByStatus()).containsEntry(EntryStatus.WON, (long) SEATS)
                .containsEntry(EntryStatus.WAITLISTED, (long) (FANS.size() - SEATS));

        // Re-run the draw ourselves from the public data only: the revealed seed and the fan ids.
        assertThat(FairDraw.commitmentOf(result.revealedSeed())).isEqualTo(result.seedCommitment());
        List<String> expectedOrder = FairDraw.rank(result.revealedSeed(), FANS, Function.identity());
        for (int i = 0; i < expectedOrder.size(); i++) {
            EntryResponse entry = entries.myEntry(eventId, expectedOrder.get(i));
            assertThat(entry.drawRank()).isEqualTo(i + 1);
            assertThat(entry.status()).isEqualTo(i < SEATS ? EntryStatus.WON : EntryStatus.WAITLISTED);
            assertThat(entry.drawScore()).isEqualTo(FairDraw.scoreOf(result.revealedSeed(), expectedOrder.get(i)));
        }
    }

    @Test
    void theDrawRunsOnlyOnce() {
        registerEveryone();
        clock.set(CLOSES);
        draws.draw(eventId, organizer);

        assertCode(() -> draws.draw(eventId, organizer), ErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void onlyWinnersCanConfirm() {
        List<String> order = drawAndGetOrder();

        assertThat(entries.confirm(eventId, order.get(0)).status()).isEqualTo(EntryStatus.CONFIRMED);
        assertCode(() -> entries.confirm(eventId, order.get(SEATS)), ErrorCode.INVALID_STATE_TRANSITION);
        assertCode(() -> entries.confirm(eventId, order.get(0)), ErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void unconfirmedSeatsGoToTheWaitlistInRankOrder() {
        List<String> order = drawAndGetOrder();
        entries.confirm(eventId, order.get(0));          // rank 1 confirms, ranks 2 and 3 don't

        clock.advance(Duration.ofHours(25));               // the 24h payment window has passed
        int expired = draws.expireOffersAndPromote(eventId);

        assertThat(expired).isEqualTo(2);
        assertThat(status(order.get(0))).isEqualTo(EntryStatus.CONFIRMED);
        assertThat(status(order.get(1))).isEqualTo(EntryStatus.EXPIRED);
        assertThat(status(order.get(2))).isEqualTo(EntryStatus.EXPIRED);
        assertThat(status(order.get(3))).isEqualTo(EntryStatus.WON);   // first two on the waitlist move up
        assertThat(status(order.get(4))).isEqualTo(EntryStatus.WON);
        assertThat(status(order.get(5))).isEqualTo(EntryStatus.WAITLISTED);

        // Never more seats handed out than exist.
        var counts = draws.summary(eventId).entriesByStatus();
        assertThat(counts.getOrDefault(EntryStatus.WON, 0L) + counts.getOrDefault(EntryStatus.CONFIRMED, 0L))
                .isEqualTo(SEATS);

        assertCode(() -> entries.confirm(eventId, order.get(1)), ErrorCode.OFFER_EXPIRED);
    }

    @Test
    void aWinnerCantConfirmAfterTheDeadlineEvenBeforeTheJobRuns() {
        List<String> order = drawAndGetOrder();
        clock.advance(Duration.ofHours(24));

        assertCode(() -> entries.confirm(eventId, order.get(0)), ErrorCode.OFFER_EXPIRED);
    }

    @Test
    void theSeedStaysHiddenUntilTheDraw() {
        assertThat(draws.summary(eventId).revealedSeed()).isNull();
        assertThat(draws.summary(eventId).seedCommitment()).isNotNull();
    }

    private List<String> drawAndGetOrder() {
        registerEveryone();
        clock.set(CLOSES);
        String seed = draws.draw(eventId, organizer).revealedSeed();
        return FairDraw.rank(seed, FANS, Function.identity());
    }

    private void registerEveryone() {
        clock.set(OPENS);
        FANS.forEach(fan -> entries.register(eventId, fan));
    }

    private EntryStatus status(String fan) {
        return entries.myEntry(eventId, fan).status();
    }

    private static void assertCode(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.code()).isEqualTo(expected));
    }
}
