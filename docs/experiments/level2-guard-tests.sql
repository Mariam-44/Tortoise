-- Run these ONE AT A TIME (click inside one, press Ctrl+Enter). Each one should be REJECTED.

-- 1. The same event again -> violates one_active_event_per_slot
INSERT INTO events (name, venue, total_seats, event_starts_at, event_ends_at, event_day, status)
VALUES ('Derby', 'Cairo Stadium', 500, '2027-01-10 19:00Z', '2027-01-10 21:00Z', '2027-01-10', 'DRAFT');

-- 2. Capital letters -> the same violation, because the index uses lower()
INSERT INTO events (name, venue, total_seats, event_starts_at, event_ends_at, event_day, status)
VALUES ('DERBY', 'cairo stadium', 500, '2027-01-10 19:00Z', '2027-01-10 21:00Z', '2027-01-10', 'DRAFT');

-- 3. Zero seats -> violates events_total_seats_check
INSERT INTO events (name, venue, total_seats, event_starts_at, event_ends_at, event_day, status)
VALUES ('Concert', 'Hall A', 0, '2027-02-10 19:00Z', '2027-02-10 21:00Z', '2027-02-10', 'DRAFT');
