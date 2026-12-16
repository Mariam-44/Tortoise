package com.tortoise.draw;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every {@code tortoise.expiry.interval}, frees seats whose winners didn't confirm in time.
 * Each event runs in its own transaction, so one failing event doesn't block the others.
 * Turned off in tests ({@code tortoise.expiry.enabled=false}), which call the service directly.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "tortoise.expiry.enabled", havingValue = "true", matchIfMissing = true)
class OfferExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(OfferExpiryJob.class);

    private final DrawService drawService;

    OfferExpiryJob(DrawService drawService) {
        this.drawService = drawService;
    }

    @Scheduled(fixedDelayString = "${tortoise.expiry.interval}")
    void run() {
        for (Long eventId : drawService.eventsWithExpiredOffers()) {
            try {
                drawService.expireOffersAndPromote(eventId);
            } catch (RuntimeException ex) {
                log.error("Could not process expired offers for event {}", eventId, ex);
            }
        }
    }
}
