package com.tortoise.draw.dto;

import java.time.Instant;
import java.util.Map;

import com.tortoise.entry.EntryStatus;
import com.tortoise.event.EventStatus;

/**
 * Public draw record: enough for anyone to check the draw was fair.
 *
 * @param entriesByStatus how many entries are in each status right now
 */
public record DrawResponse(
        Long eventId,
        EventStatus eventStatus,
        int totalSeats,
        String seedCommitment,
        String revealedSeed,
        Instant drawnAt,
        String algorithm,
        long totalEntries,
        Map<EntryStatus, Long> entriesByStatus) {

    public static final String ALGORITHM =
            "commitment = sha256(seed); score(fan) = sha256(seed + \":\" + fanId); lowest score = rank 1; "
                    + "ranks 1..totalSeats win, the rest are waitlisted in rank order";
}
