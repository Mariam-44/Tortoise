package com.tortoise.event;

import java.time.LocalDate;
import java.time.ZoneOffset;

import org.springframework.data.jpa.domain.Specification;

/** Optional filters for GET /events, combined only when the caller sends them. */
final class EventSpecifications {

    private EventSpecifications() {
    }

    static Specification<Event> hasStatus(EventStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    static Specification<Event> startsOnOrAfter(LocalDate from) {
        return (root, query, cb) -> from == null ? null
                : cb.greaterThanOrEqualTo(root.get("eventStartsAt"), from.atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    static Specification<Event> startsOnOrBefore(LocalDate to) {
        return (root, query, cb) -> to == null ? null
                : cb.lessThan(root.get("eventStartsAt"), to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
    }
}
