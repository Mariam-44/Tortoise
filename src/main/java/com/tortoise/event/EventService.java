package com.tortoise.event;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tortoise.common.PageResponse;
import com.tortoise.common.error.ApiError;
import com.tortoise.common.error.ApiException;
import com.tortoise.common.error.Constraints;
import com.tortoise.common.error.ErrorCode;
import com.tortoise.draw.FairDraw;
import com.tortoise.event.dto.CreateEventRequest;
import com.tortoise.event.dto.EventResponse;
import com.tortoise.event.dto.UpdateEventRequest;
import com.tortoise.security.Actor;

@Service
public class EventService {

    /** The draw and confirmations need time between registration closing and the event. */
    static final Duration MIN_GAP_BEFORE_EVENT = Duration.ofHours(24);
    static final int MAX_PAGE_SIZE = 100;
    private static final String SLOT_CONSTRAINT = "one_active_event_per_slot";

    private final EventRepository repository;
    private final Clock clock;

    public EventService(EventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public EventResponse create(CreateEventRequest request, Actor actor) {
        Instant now = clock.instant();

        Event event = new Event();
        event.setOrganizerId(actor.userId());
        event.setName(request.name().strip());
        event.setDescription(stripToNull(request.description()));
        event.setVenue(request.venue().strip());
        event.setTotalSeats(request.totalSeats());
        event.setRegistrationOpensAt(request.registrationOpensAt());
        event.setRegistrationClosesAt(request.registrationClosesAt());
        event.setEventStartsAt(request.eventStartsAt());
        event.setEventEndsAt(request.eventEndsAt());

        validateRules(event, now);

        event.setStatus(EventStatus.DRAFT);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return EventResponse.from(store(event), now);
    }

    @Transactional(readOnly = true)
    public PageResponse<EventResponse> list(LocalDate from, LocalDate to, EventStatus status, int page, int size) {
        List<ApiError.FieldError> errors = new ArrayList<>();
        if (page < 0) {
            errors.add(new ApiError.FieldError("page", "must be 0 or greater"));
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            errors.add(new ApiError.FieldError("size", "must be between 1 and " + MAX_PAGE_SIZE));
        }
        if (from != null && to != null && from.isAfter(to)) {
            errors.add(new ApiError.FieldError("to", "must be on or after 'from'"));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Request has invalid parameters", errors);
        }

        Instant now = clock.instant();
        Specification<Event> filters = Specification.allOf(
                EventSpecifications.hasStatus(status),
                EventSpecifications.startsOnOrAfter(from),
                EventSpecifications.startsOnOrBefore(to));
        var pageable = PageRequest.of(page, size, Sort.by("eventStartsAt", "id"));
        return PageResponse.from(repository.findAll(filters, pageable), e -> EventResponse.from(e, now));
    }

    @Transactional(readOnly = true)
    public EventResponse get(Long id) {
        return EventResponse.from(findOrThrow(id), clock.instant());
    }

    /**
     * Changes the loaded entity and lets Hibernate write it at commit (dirty checking).
     * If a rule fails we throw before commit, so the transaction rolls back and nothing is saved.
     */
    @Transactional
    public EventResponse update(Long id, UpdateEventRequest request, Actor actor) {
        Instant now = clock.instant();
        Event event = findOrThrow(id);
        requireCanManage(event, actor);

        switch (event.getStatus()) {
            case CANCELLED -> throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION,
                    "A cancelled event can't be changed");
            case PUBLISHED, DRAWN -> {
                if (request.changesMoreThanDescription()) {
                    throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION,
                            "Only the description can change after an event is published");
                }
                if (request.description() != null) {
                    event.setDescription(stripToNull(request.description()));
                }
            }
            case DRAFT -> {
                if (request.name() != null) event.setName(request.name().strip());
                if (request.description() != null) event.setDescription(stripToNull(request.description()));
                if (request.venue() != null) event.setVenue(request.venue().strip());
                if (request.totalSeats() != null) event.setTotalSeats(request.totalSeats());
                if (request.registrationOpensAt() != null) event.setRegistrationOpensAt(request.registrationOpensAt());
                if (request.registrationClosesAt() != null) event.setRegistrationClosesAt(request.registrationClosesAt());
                if (request.eventStartsAt() != null) event.setEventStartsAt(request.eventStartsAt());
                if (request.eventEndsAt() != null) event.setEventEndsAt(request.eventEndsAt());
                validateRules(event, now);
            }
        }

        event.setUpdatedAt(now);
        // A DRAFT edit can move the event onto another event's name, venue or day: the unique index catches that.
        return EventResponse.from(store(event), now);
    }

    /** Publishing fixes the draw seed and makes its SHA-256 public, before anyone can register. */
    @Transactional
    public EventResponse publish(Long id, Actor actor) {
        Instant now = clock.instant();
        Event event = findOrThrow(id);
        requireCanManage(event, actor);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Only a DRAFT event can be published (current status: " + event.getStatus() + ")");
        }
        // Dates were valid at creation, but time has passed since then.
        validateRules(event, now);

        String seed = FairDraw.newSeed();
        event.setSecretSeed(seed);
        event.setSeedCommitment(FairDraw.commitmentOf(seed));
        event.setStatus(EventStatus.PUBLISHED);
        event.setUpdatedAt(now);
        return EventResponse.from(store(event), now);
    }

    @Transactional
    public EventResponse cancel(Long id, Actor actor) {
        Instant now = clock.instant();
        Event event = findOrThrow(id);
        requireCanManage(event, actor);
        switch (event.getStatus()) {
            case CANCELLED -> throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION, "Event is already cancelled");
            case DRAWN -> throw new ApiException(ErrorCode.INVALID_STATE_TRANSITION,
                    "The draw has already run. Cancelling after the draw needs refunds, which Tortoise doesn't handle yet");
            default -> {
            }
        }
        event.setStatus(EventStatus.CANCELLED);
        event.setUpdatedAt(now);
        return EventResponse.from(store(event), now);
    }

    /**
     * Ownership check. Lives in the service, not the URL rules, because it needs the event's data.
     * Checked before any business rule, so a stranger learns nothing about the event's state.
     */
    public static void requireCanManage(Event event, Actor actor) {
        if (!actor.canManageEventOwnedBy(event.getOrganizerId())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "You can only manage events you organize");
        }
    }

    private Event findOrThrow(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND, "Event " + id + " doesn't exist"));
    }

    /**
     * Writes now (flush) instead of at commit, so a broken unique index shows up here, where we can
     * turn it into a clear 409. The database checks and writes in one step: no gap for a parallel request.
     */
    private Event store(Event event) {
        try {
            return repository.saveAndFlush(event);
        } catch (DataIntegrityViolationException ex) {
            if (Constraints.violated(ex, SLOT_CONSTRAINT)) {
                throw new ApiException(ErrorCode.DUPLICATE_EVENT,
                        "An active event with this name and venue already exists on that day");
            }
            throw ex;
        }
    }

    private void validateRules(Event event, Instant now) {
        List<ApiError.FieldError> errors = new ArrayList<>();

        if (event.getName().length() < 3) {
            errors.add(new ApiError.FieldError("name", "must be at least 3 characters"));
        }
        if (event.getVenue().isEmpty()) {
            errors.add(new ApiError.FieldError("venue", "must not be blank"));
        }

        requireFuture("registrationOpensAt", event.getRegistrationOpensAt(), now, errors);
        requireFuture("registrationClosesAt", event.getRegistrationClosesAt(), now, errors);
        requireFuture("eventStartsAt", event.getEventStartsAt(), now, errors);
        requireFuture("eventEndsAt", event.getEventEndsAt(), now, errors);

        if (!event.getRegistrationOpensAt().isBefore(event.getRegistrationClosesAt())) {
            errors.add(new ApiError.FieldError("registrationClosesAt", "must be after registrationOpensAt"));
        }
        if (event.getRegistrationClosesAt().plus(MIN_GAP_BEFORE_EVENT).isAfter(event.getEventStartsAt())) {
            errors.add(new ApiError.FieldError("registrationClosesAt",
                    "must be at least " + MIN_GAP_BEFORE_EVENT.toHours() + " hours before eventStartsAt"));
        }
        if (!event.getEventStartsAt().isBefore(event.getEventEndsAt())) {
            errors.add(new ApiError.FieldError("eventEndsAt", "must be after eventStartsAt"));
        }

        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Event breaks one or more rules", errors);
        }
    }

    private static void requireFuture(String field, Instant value, Instant now, List<ApiError.FieldError> errors) {
        if (!value.isAfter(now)) {
            errors.add(new ApiError.FieldError(field, "must be in the future"));
        }
    }

    private static String stripToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
