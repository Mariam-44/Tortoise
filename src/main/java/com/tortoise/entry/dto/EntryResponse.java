package com.tortoise.entry.dto;

import java.time.Instant;

import com.tortoise.draw.FairDraw;
import com.tortoise.entry.Entry;
import com.tortoise.entry.EntryStatus;
import com.tortoise.event.Event;
import com.tortoise.event.EventStatus;

/**
 * What a fan sees about their own entry.
 *
 * @param drawScore {@code sha256(seed + ":" + fanId)}, shown after the draw so the fan can re-check it
 */
public record EntryResponse(
        Long id,
        Long eventId,
        String fanId,
        EntryStatus status,
        Integer drawRank,
        String drawScore,
        Instant offerExpiresAt,
        Instant confirmedAt,
        Instant createdAt) {

    public static EntryResponse from(Entry entry) {
        Event event = entry.getEvent();
        String score = event.getStatus() == EventStatus.DRAWN
                ? FairDraw.scoreOf(event.getSecretSeed(), entry.getFanId())
                : null;
        return new EntryResponse(entry.getId(), event.getId(), entry.getFanId(), entry.getStatus(),
                entry.getDrawRank(), score, entry.getOfferExpiresAt(), entry.getConfirmedAt(), entry.getCreatedAt());
    }
}
