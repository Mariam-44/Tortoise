-- Level 2 practice database. Safe to run more than once.
-- This is our playground: the real schema will be created by the app later in Level 2.

CREATE TABLE IF NOT EXISTS events (
    id                BIGSERIAL PRIMARY KEY,
    name              VARCHAR(120) NOT NULL,
    venue             VARCHAR(200) NOT NULL,
    total_seats       INT NOT NULL CHECK (total_seats BETWEEN 1 AND 200000),
    event_starts_at   TIMESTAMPTZ NOT NULL,
    event_ends_at     TIMESTAMPTZ NOT NULL,
    event_day         DATE NOT NULL,
    status            VARCHAR(20) NOT NULL,
    version           INT NOT NULL DEFAULT 0,
    CHECK (event_starts_at < event_ends_at)
);

CREATE UNIQUE INDEX IF NOT EXISTS one_active_event_per_slot
    ON events (lower(name), lower(venue), event_day)
    WHERE status <> 'CANCELLED';

-- ON CONFLICT DO NOTHING: if Derby is already there, skip it quietly instead of failing.
INSERT INTO events (name, venue, total_seats, event_starts_at, event_ends_at, event_day, status)
VALUES ('Derby', 'Cairo Stadium', 500, '2027-01-10 19:00Z', '2027-01-10 21:00Z', '2027-01-10', 'DRAFT')
ON CONFLICT DO NOTHING;

SELECT * FROM events;
