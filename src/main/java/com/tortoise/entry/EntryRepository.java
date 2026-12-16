package com.tortoise.entry;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EntryRepository extends JpaRepository<Entry, Long> {

    Optional<Entry> findByEventIdAndFanId(Long eventId, String fanId);

    /** Locks the fan's entry, so confirming and the expiry job can't both act on it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select en from Entry en where en.event.id = :eventId and en.fanId = :fanId")
    Optional<Entry> findForUpdate(@Param("eventId") Long eventId, @Param("fanId") String fanId);

    List<Entry> findByEventIdOrderByIdAsc(Long eventId);

    @Query("""
            select distinct en.event.id from Entry en
            where en.status = com.tortoise.entry.EntryStatus.WON and en.offerExpiresAt <= :now""")
    List<Long> findEventIdsWithExpiredOffers(@Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select en from Entry en
            where en.event.id = :eventId
              and en.status = com.tortoise.entry.EntryStatus.WON and en.offerExpiresAt <= :now""")
    List<Entry> lockExpiredOffers(@Param("eventId") Long eventId, @Param("now") Instant now);

    @Query("""
            select en from Entry en
            where en.event.id = :eventId and en.status = com.tortoise.entry.EntryStatus.WAITLISTED
            order by en.drawRank asc""")
    List<Entry> findWaitlist(@Param("eventId") Long eventId, Limit limit);

    /** Interface projection: Spring Data fills it from the query, without loading whole entities. */
    interface StatusCount {
        EntryStatus getStatus();

        long getTotal();
    }

    @Query("""
            select en.status as status, count(en) as total from Entry en
            where en.event.id = :eventId group by en.status""")
    List<StatusCount> countByStatus(@Param("eventId") Long eventId);
}
