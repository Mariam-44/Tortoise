package com.tortoise.entry;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.tortoise.event.Event;

/** One fan's place in one event's draw. Mapped to the {@code entries} table. */
@Entity
@Table(name = "entries")
public class Entry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** LAZY: loading an entry doesn't load its event unless we touch it. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id")
    private Event event;

    private String fanId;

    @Enumerated(EnumType.STRING)
    private EntryStatus status;

    /** 1 = best. Set by the draw. */
    private Integer drawRank;

    /** Only for WON: the seat goes to the waitlist if it isn't confirmed by then. */
    private Instant offerExpiresAt;

    private Instant confirmedAt;
    private Instant createdAt;
    private Instant updatedAt;

    @Version
    private long version;

    protected Entry() {
        // for JPA
    }

    public Entry(Event event, String fanId, Instant now) {
        this.event = event;
        this.fanId = fanId;
        this.status = EntryStatus.REGISTERED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void win(int rank, Instant offerExpiresAt, Instant now) {
        this.drawRank = rank;
        offerSeat(offerExpiresAt, now);
    }

    public void waitlist(int rank, Instant now) {
        this.drawRank = rank;
        this.status = EntryStatus.WAITLISTED;
        this.updatedAt = now;
    }

    /** A waitlisted fan moves up because a winner didn't confirm in time. */
    public void offerSeat(Instant offerExpiresAt, Instant now) {
        this.status = EntryStatus.WON;
        this.offerExpiresAt = offerExpiresAt;
        this.updatedAt = now;
    }

    public void confirm(Instant now) {
        this.status = EntryStatus.CONFIRMED;
        this.confirmedAt = now;
        this.updatedAt = now;
    }

    public void expire(Instant now) {
        this.status = EntryStatus.EXPIRED;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public Event getEvent() { return event; }
    public String getFanId() { return fanId; }
    public EntryStatus getStatus() { return status; }
    public Integer getDrawRank() { return drawRank; }
    public Instant getOfferExpiresAt() { return offerExpiresAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
