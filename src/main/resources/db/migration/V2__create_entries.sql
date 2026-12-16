-- Entries: one fan's place in one event's draw.

CREATE TABLE entries (
    id                BIGSERIAL    PRIMARY KEY,
    event_id          BIGINT       NOT NULL REFERENCES events (id),
    fan_id            VARCHAR(100) NOT NULL,
    status            VARCHAR(20)  NOT NULL
                      CHECK (status IN ('REGISTERED', 'WON', 'WAITLISTED', 'CONFIRMED', 'EXPIRED')),
    draw_rank         INT,
    offer_expires_at  TIMESTAMPTZ,
    confirmed_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL,
    version           BIGINT       NOT NULL DEFAULT 0,

    -- "One entry per person" is a database rule, not an if-statement: parallel requests can't beat it.
    CONSTRAINT one_entry_per_fan UNIQUE (event_id, fan_id),
    CONSTRAINT won_needs_deadline CHECK (status <> 'WON' OR offer_expires_at IS NOT NULL),
    CONSTRAINT drawn_needs_rank   CHECK (status = 'REGISTERED' OR draw_rank IS NOT NULL)
);

-- The expiry job looks for offers past their deadline.
CREATE INDEX entries_open_offers ON entries (offer_expires_at) WHERE status = 'WON';
-- Promotion takes the waitlist in rank order.
CREATE INDEX entries_waitlist ON entries (event_id, draw_rank) WHERE status = 'WAITLISTED';
