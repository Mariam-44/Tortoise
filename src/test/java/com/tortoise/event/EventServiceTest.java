package com.tortoise.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.ErrorCode;
import com.tortoise.draw.FairDraw;
import com.tortoise.event.dto.EventResponse;
import com.tortoise.event.dto.UpdateEventRequest;
import com.tortoise.support.IntegrationTest;
import com.tortoise.support.Race;

class EventServiceTest extends IntegrationTest {

    @Autowired
    EventService service;

    @Autowired
    EventRepository repository;

    @RepeatedTest(5)
    void fiftyParallelCreatesOfTheSameEventLetExactlyOneWin() throws Exception {
        List<ErrorCode> results = Race.run(50, n -> service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer));

        assertThat(Race.successes(results)).isEqualTo(1);
        assertThat(results).filteredOn(r -> r != null).containsOnly(ErrorCode.DUPLICATE_EVENT);
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void theDuplicateRuleIgnoresCase() {
        service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer);

        assertThatThrownBy(() -> service.create(eventRequest("AL AHLY VS ZAMALEK", 500), organizer))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.code()).isEqualTo(ErrorCode.DUPLICATE_EVENT));
    }

    @Test
    void renamingAnEventIntoAnExistingOneIsRejected() {
        service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer);
        EventResponse concert = service.create(eventRequest("Concert", 500), organizer);

        assertThatThrownBy(() -> service.update(concert.id(), patch("al ahly vs zamalek", null), organizer))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.code()).isEqualTo(ErrorCode.DUPLICATE_EVENT));
        assertThat(service.get(concert.id()).name()).isEqualTo("Concert");
    }

    @Test
    void aCancelledEventFreesItsName() {
        EventResponse first = service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer);
        service.cancel(first.id(), organizer);

        EventResponse second = service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer);

        assertThat(second.status()).isEqualTo(EventStatus.DRAFT);
    }

    @Test
    void publishingCommitsToASeedWithoutRevealingIt() {
        EventResponse created = service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer);

        EventResponse published = service.publish(created.id(), organizer);

        assertThat(published.seedCommitment()).matches("[0-9a-f]{64}");
        assertThat(published.revealedSeed()).isNull();
        Event stored = repository.findById(created.id()).orElseThrow();
        assertThat(FairDraw.commitmentOf(stored.getSecretSeed())).isEqualTo(published.seedCommitment());
    }

    @Test
    void afterPublishingOnlyTheDescriptionCanChange() {
        EventResponse event = service.publish(service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer).id(), organizer);

        assertThatThrownBy(() -> service.update(event.id(), patch("New name", null), organizer))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INVALID_STATE_TRANSITION));
        assertThat(service.update(event.id(), patch(null, "Gates open at 17:00"), organizer).description())
                .isEqualTo("Gates open at 17:00");
    }

    /**
     * Lost-update check: 20 organizers edit the same event at once. With @Version each save either
     * lands or gets CONCURRENT_UPDATE, never silently overwrites. So the version must go up exactly
     * once per success.
     */
    @Test
    void parallelEditsNeverLoseAnUpdate() throws Exception {
        EventResponse event = service.create(eventRequest("Al Ahly vs Zamalek", 500), organizer);
        long versionBefore = repository.findById(event.id()).orElseThrow().getVersion();

        List<ErrorCode> results = Race.run(20, n -> service.update(event.id(), patch(null, "edit " + n), organizer));

        long successes = Race.successes(results);
        assertThat(results).filteredOn(r -> r != null).containsOnly(ErrorCode.CONCURRENT_UPDATE);
        assertThat(successes).isPositive();
        assertThat(repository.findById(event.id()).orElseThrow().getVersion()).isEqualTo(versionBefore + successes);
    }

    private static UpdateEventRequest patch(String name, String description) {
        return new UpdateEventRequest(name, description, null, null, null, null, null, null);
    }
}
