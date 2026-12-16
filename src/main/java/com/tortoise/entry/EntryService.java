package com.tortoise.entry;

import java.time.Clock;
import java.time.Instant;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.Constraints;
import com.tortoise.common.error.ErrorCode;
import com.tortoise.entry.dto.EntryResponse;
import com.tortoise.event.Event;
import com.tortoise.event.EventRepository;

@Service
public class EntryService {

    private static final Pattern FAN_ID = Pattern.compile("[A-Za-z0-9._@+-]{3,100}");
    private static final String ONE_ENTRY_CONSTRAINT = "one_entry_per_fan";

    private final EntryRepository entries;
    private final EventRepository events;
    private final Clock clock;

    public EntryService(EntryRepository entries, EventRepository events, Clock clock) {
        this.entries = entries;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Registering early gives no advantage: the rank comes from the draw, not from arrival order.
     * <p>
     * The event row is read with FOR SHARE. Registrations don't block each other, but the draw
     * (FOR UPDATE) waits until every registration in flight has committed, so none is missed.
     */
    @Transactional
    public EntryResponse register(Long eventId, String fanId) {
        requireValidFanId(fanId);
        Instant now = clock.instant();
        Event event = events.findByIdForShare(eventId)
                .orElseThrow(() -> eventNotFound(eventId));

        if (!event.isRegistrationOpen(now)) {
            throw new ApiException(ErrorCode.REGISTRATION_CLOSED, "Registration for event " + eventId
                    + " isn't open (status " + event.getStatus() + ", window "
                    + event.getRegistrationOpensAt() + " to " + event.getRegistrationClosesAt() + ")");
        }

        try {
            return EntryResponse.from(entries.saveAndFlush(new Entry(event, fanId, now)));
        } catch (DataIntegrityViolationException ex) {
            if (Constraints.violated(ex, ONE_ENTRY_CONSTRAINT)) {
                throw new ApiException(ErrorCode.ALREADY_REGISTERED,
                        "You already have an entry for event " + eventId + ". One entry per person");
            }
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public EntryResponse myEntry(Long eventId, String fanId) {
        requireValidFanId(fanId);
        return entries.findByEventIdAndFanId(eventId, fanId)
                .map(EntryResponse::from)
                .orElseThrow(() -> entryNotFound(eventId));
    }

    /**
     * The winner claims their seat (payment would plug in here). The entry row is locked, and the
     * deadline is checked under that lock, so this and the expiry job can never both succeed.
     */
    @Transactional
    public EntryResponse confirm(Long eventId, String fanId) {
        requireValidFanId(fanId);
        Instant now = clock.instant();
        Entry entry = entries.findForUpdate(eventId, fanId)
                .orElseThrow(() -> entryNotFound(eventId));

        switch (entry.getStatus()) {
            case CONFIRMED -> throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION, "Your seat is already confirmed");
            case WON -> {
                if (!now.isBefore(entry.getOfferExpiresAt())) {
                    throw new ApiException(ErrorCode.OFFER_EXPIRED,
                            "Your offer expired at " + entry.getOfferExpiresAt() + ". The seat went to the waitlist");
                }
            }
            case EXPIRED -> throw new ApiException(ErrorCode.OFFER_EXPIRED,
                    "Your offer expired at " + entry.getOfferExpiresAt() + ". The seat went to the waitlist");
            default -> throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Only a winning entry can be confirmed (yours is " + entry.getStatus() + ")");
        }

        entry.confirm(now);
        return EntryResponse.from(entry);
    }

    private static void requireValidFanId(String fanId) {
        if (fanId == null || !FAN_ID.matcher(fanId).matches()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Fan id must be 3-100 characters: letters, digits and . _ @ + -");
        }
    }

    private static ApiException eventNotFound(Long eventId) {
        return new ApiException(ErrorCode.EVENT_NOT_FOUND, "Event " + eventId + " doesn't exist");
    }

    private static ApiException entryNotFound(Long eventId) {
        return new ApiException(ErrorCode.ENTRY_NOT_FOUND, "You have no entry for event " + eventId);
    }
}
