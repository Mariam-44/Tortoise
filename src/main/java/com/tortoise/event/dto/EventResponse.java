package com.tortoise.event.dto;

import java.time.Instant;

import com.tortoise.event.Event;
import com.tortoise.event.EventStatus;

/**
 * @param seedCommitment SHA-256 of the draw seed, published before registration closes
 * @param revealedSeed   the seed itself, shown only once the draw has run, so anyone can re-check it
 */
public record EventResponse(
        Long id,
        String name,
        String description,
        String venue,
        int totalSeats,
        Instant registrationOpensAt,
        Instant registrationClosesAt,
        Instant eventStartsAt,
        Instant eventEndsAt,
        EventStatus status,
        boolean registrationOpen,
        String seedCommitment,
        String revealedSeed,
        Instant drawnAt,
        Long organizerId,
        Instant createdAt,
        Instant updatedAt) {

    public static EventResponse from(Event event, Instant now) {
        return new EventResponse(
                event.getId(),
                event.getName(),
                event.getDescription(),
                event.getVenue(),
                event.getTotalSeats(),
                event.getRegistrationOpensAt(),
                event.getRegistrationClosesAt(),
                event.getEventStartsAt(),
                event.getEventEndsAt(),
                event.getStatus(),
                event.isRegistrationOpen(now),
                event.getSeedCommitment(),
                event.getStatus() == EventStatus.DRAWN ? event.getSecretSeed() : null,
                event.getDrawnAt(),
                event.getOrganizerId(),
                event.getCreatedAt(),
                event.getUpdatedAt());
    }
}
