-- Events: the thing fans register for. Rules the database can enforce live here, so no code path
-- (and no race between two requests) can break them.

CREATE TABLE events (
    id                      BIGSERIAL    PRIMARY KEY,
    name                    VARCHAR(120) NOT NULL,
    description             VARCHAR(2000),
    venue                   VARCHAR(200) NOT NULL,
    total_seats             INT          NOT NULL CHECK (total_seats BETWEEN 1 AND 200000),
    registration_opens_at   TIMESTAMPTZ  NOT NULL,
    registration_closes_at  TIMESTAMPTZ  NOT NULL,
    event_starts_at         TIMESTAMPTZ  NOT NULL,
    event_ends_at           TIMESTAMPTZ  NOT NULL,
    status                  VARCHAR(20)  NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'DRAWN', 'CANCELLED')),

    -- Commit-reveal draw: the SHA-256 of the seed is public from publish time,
    -- the seed itself is only shown after the draw.
    seed_commitment         VARCHAR(64),
    secret_seed             VARCHAR(64),
    drawn_at                TIMESTAMPTZ,

    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,
    version                 BIGINT       NOT NULL DEFAULT 0,

    CONSTRAINT registration_window_order CHECK (registration_opens_at < registration_closes_at),
    CONSTRAINT event_time_order          CHECK (event_starts_at < event_ends_at),
    CONSTRAINT seed_set_once_published   CHECK (status = 'DRAFT' OR status = 'CANCELLED' OR secret_seed IS NOT NULL)
);

-- One active event per name + venue + UTC day, ignoring case. Cancelled events free their slot.
-- Replaces the in-memory "activeSlots" map from the first version of Tortoise.
CREATE UNIQUE INDEX one_active_event_per_slot
    ON events (lower(name), lower(venue), ((event_starts_at AT TIME ZONE 'UTC')::date))
    WHERE status <> 'CANCELLED';

CREATE INDEX events_starts_at ON events (event_starts_at);
