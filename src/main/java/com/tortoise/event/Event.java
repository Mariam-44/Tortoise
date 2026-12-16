package com.tortoise.event;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Internal model, mapped to the {@code events} table. Never returned from the API directly:
 * controllers map it to {@code EventResponse}, which hides {@link #secretSeed} until the draw.
 */
@Entity
@Table(name = "events")
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private String description;
    private String venue;
    private int totalSeats;
    private Instant registrationOpensAt;
    private Instant registrationClosesAt;
    private Instant eventStartsAt;
    private Instant eventEndsAt;

    @Enumerated(EnumType.STRING)
    private EventStatus status;

    /** SHA-256 of {@link #secretSeed}, public from the moment the event is published. */
    private String seedCommitment;

    /** Random seed chosen at publish time and revealed only after the draw. */
    private String secretSeed;

    private Instant drawnAt;

    /** The ORGANIZER who created the event. Only they (or an ADMIN) can change, publish, cancel or draw it. */
    private Long organizerId;

    private Instant createdAt;
    private Instant updatedAt;

    /** Optimistic locking: two organizers saving the same event at once can't overwrite each other. */
    @Version
    private long version;

    public boolean isRegistrationOpen(Instant now) {
        return status == EventStatus.PUBLISHED
                && !now.isBefore(registrationOpensAt)
                && now.isBefore(registrationClosesAt);
    }

    public Long getId() { return id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getVenue() { return venue; }
    public void setVenue(String venue) { this.venue = venue; }

    public int getTotalSeats() { return totalSeats; }
    public void setTotalSeats(int totalSeats) { this.totalSeats = totalSeats; }

    public Instant getRegistrationOpensAt() { return registrationOpensAt; }
    public void setRegistrationOpensAt(Instant registrationOpensAt) { this.registrationOpensAt = registrationOpensAt; }

    public Instant getRegistrationClosesAt() { return registrationClosesAt; }
    public void setRegistrationClosesAt(Instant registrationClosesAt) { this.registrationClosesAt = registrationClosesAt; }

    public Instant getEventStartsAt() { return eventStartsAt; }
    public void setEventStartsAt(Instant eventStartsAt) { this.eventStartsAt = eventStartsAt; }

    public Instant getEventEndsAt() { return eventEndsAt; }
    public void setEventEndsAt(Instant eventEndsAt) { this.eventEndsAt = eventEndsAt; }

    public EventStatus getStatus() { return status; }
    public void setStatus(EventStatus status) { this.status = status; }

    public String getSeedCommitment() { return seedCommitment; }
    public void setSeedCommitment(String seedCommitment) { this.seedCommitment = seedCommitment; }

    public String getSecretSeed() { return secretSeed; }
    public void setSecretSeed(String secretSeed) { this.secretSeed = secretSeed; }

    public Instant getDrawnAt() { return drawnAt; }
    public void setDrawnAt(Instant drawnAt) { this.drawnAt = drawnAt; }

    public Long getOrganizerId() { return organizerId; }
    public void setOrganizerId(Long organizerId) { this.organizerId = organizerId; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public long getVersion() { return version; }
}
