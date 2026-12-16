package com.tortoise.draw;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tortoise.common.TortoiseProperties;
import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.ErrorCode;
import com.tortoise.draw.dto.DrawResponse;
import com.tortoise.entry.Entry;
import com.tortoise.entry.EntryRepository;
import com.tortoise.entry.EntryStatus;
import com.tortoise.event.Event;
import com.tortoise.event.EventRepository;
import com.tortoise.event.EventService;
import com.tortoise.event.EventStatus;
import com.tortoise.security.Actor;

@Service
public class DrawService {

    private static final Logger log = LoggerFactory.getLogger(DrawService.class);

    private final EventRepository events;
    private final EntryRepository entries;
    private final TortoiseProperties properties;
    private final Clock clock;

    public DrawService(EventRepository events, EntryRepository entries, TortoiseProperties properties, Clock clock) {
        this.events = events;
        this.entries = entries;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Runs the draw once. The event row is locked FOR UPDATE, so if two requests arrive together
     * the second waits, then sees status DRAWN and gets a 409. The draw can never run twice.
     */
    @Transactional
    public DrawResponse draw(Long eventId, Actor actor) {
        Instant now = clock.instant();
        Event event = events.findByIdForUpdate(eventId)
                .orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND, "Event " + eventId + " doesn't exist"));
        EventService.requireCanManage(event, actor);

        if (event.getStatus() != EventStatus.PUBLISHED) {
            throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Only a PUBLISHED event can be drawn (current status: " + event.getStatus() + ")");
        }
        if (now.isBefore(event.getRegistrationClosesAt())) {
            throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Registration is still open until " + event.getRegistrationClosesAt() + ". The draw runs after it closes");
        }
        String seed = event.getSecretSeed();
        if (!FairDraw.commitmentOf(seed).equals(event.getSeedCommitment())) {
            // Someone changed the seed after it was published. Refuse rather than run an unfair draw.
            throw new IllegalStateException("Seed of event " + eventId + " doesn't match its published commitment");
        }

        List<Entry> ranked = FairDraw.rank(seed, entries.findByEventIdOrderByIdAsc(eventId), Entry::getFanId);
        Instant offerExpiresAt = offerDeadline(event, now);
        int seats = event.getTotalSeats();
        for (int i = 0; i < ranked.size(); i++) {
            int rank = i + 1;
            if (rank <= seats) {
                ranked.get(i).win(rank, offerExpiresAt, now);
            } else {
                ranked.get(i).waitlist(rank, now);
            }
        }

        event.setStatus(EventStatus.DRAWN);
        event.setDrawnAt(now);
        event.setUpdatedAt(now);
        log.info("Drew event {}: {} entries, {} seats", eventId, ranked.size(), seats);
        return summary(event, entries.countByStatus(eventId));
    }

    @Transactional(readOnly = true)
    public DrawResponse summary(Long eventId) {
        Event event = events.findById(eventId)
                .orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND, "Event " + eventId + " doesn't exist"));
        return summary(event, entries.countByStatus(eventId));
    }

    /**
     * Expires unconfirmed offers past their deadline and gives each freed seat to the next fan on
     * the waitlist. Locks the event row first, so two runs (two app instances, or the job and a
     * test) can't promote the same waitlisted fan twice.
     *
     * @return how many offers expired
     */
    @Transactional
    public int expireOffersAndPromote(Long eventId) {
        Instant now = clock.instant();
        Event event = events.findByIdForUpdate(eventId).orElseThrow();
        List<Entry> expired = entries.lockExpiredOffers(eventId, now);
        if (expired.isEmpty()) {
            return 0;
        }
        expired.forEach(entry -> entry.expire(now));

        if (now.isBefore(event.getEventStartsAt())) {
            Instant offerExpiresAt = offerDeadline(event, now);
            entries.findWaitlist(eventId, Limit.of(expired.size()))
                    .forEach(next -> next.offerSeat(offerExpiresAt, now));
        }
        log.info("Event {}: {} offers expired, waitlist promoted", eventId, expired.size());
        return expired.size();
    }

    public List<Long> eventsWithExpiredOffers() {
        return entries.findEventIdsWithExpiredOffers(clock.instant());
    }

    /** Winners get the payment window, but never past the start of the event. */
    private Instant offerDeadline(Event event, Instant now) {
        Instant deadline = now.plus(properties.paymentWindow());
        return deadline.isBefore(event.getEventStartsAt()) ? deadline : event.getEventStartsAt();
    }

    private static DrawResponse summary(Event event, List<EntryRepository.StatusCount> counts) {
        Map<EntryStatus, Long> byStatus = new EnumMap<>(EntryStatus.class);
        long total = 0;
        for (EntryRepository.StatusCount count : counts) {
            byStatus.put(count.getStatus(), count.getTotal());
            total += count.getTotal();
        }
        boolean drawn = event.getStatus() == EventStatus.DRAWN;
        return new DrawResponse(event.getId(), event.getStatus(), event.getTotalSeats(), event.getSeedCommitment(),
                drawn ? event.getSecretSeed() : null, event.getDrawnAt(), DrawResponse.ALGORITHM, total, byStatus);
    }
}
