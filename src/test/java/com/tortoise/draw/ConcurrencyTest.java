package com.tortoise.draw;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;

import com.tortoise.common.error.ErrorCode;
import com.tortoise.entry.EntryRepository;
import com.tortoise.entry.EntryService;
import com.tortoise.entry.EntryStatus;
import com.tortoise.event.EventService;
import com.tortoise.support.IntegrationTest;
import com.tortoise.support.Race;

/**
 * The races a ticket on-sale really faces: the same fan retrying many times, thousands of fans at once,
 * and two "draw" clicks at the same moment. Each test fires 50 threads through a start gun.
 */
class ConcurrencyTest extends IntegrationTest {

    @Autowired
    EventService events;

    @Autowired
    EntryService entries;

    @Autowired
    DrawService draws;

    @Autowired
    EntryRepository entryRepository;

    private Long eventId;

    @BeforeEach
    void openRegistration() {
        eventId = events.create(eventRequest("Al Ahly vs Zamalek", 10), organizer).id();
        events.publish(eventId, organizer);
        clock.set(OPENS);
    }

    @RepeatedTest(3)
    void theSameFanSpammingRegisterGetsExactlyOneEntry() throws Exception {
        List<ErrorCode> results = Race.run(50, n -> entries.register(eventId, "bot-fan"));

        assertThat(Race.successes(results)).isEqualTo(1);
        assertThat(results).filteredOn(r -> r != null).containsOnly(ErrorCode.ALREADY_REGISTERED);
        assertThat(entryRepository.count()).isEqualTo(1);
    }

    @RepeatedTest(3)
    void fiftyDifferentFansCanAllRegisterAtOnce() throws Exception {
        List<ErrorCode> results = Race.run(50, n -> entries.register(eventId, "fan-" + n));

        assertThat(Race.successes(results)).isEqualTo(50);
    }

    @RepeatedTest(3)
    void parallelDrawRequestsRunTheDrawExactlyOnce() throws Exception {
        for (int i = 0; i < 30; i++) {
            entries.register(eventId, "fan-" + i);
        }
        clock.set(CLOSES);

        List<ErrorCode> results = Race.run(50, n -> draws.draw(eventId, organizer));

        assertThat(Race.successes(results)).isEqualTo(1);
        assertThat(results).filteredOn(r -> r != null).containsOnly(ErrorCode.INVALID_STATE_TRANSITION);
        var counts = draws.summary(eventId).entriesByStatus();
        assertThat(counts).containsEntry(EntryStatus.WON, 10L).containsEntry(EntryStatus.WAITLISTED, 20L);
    }
}
