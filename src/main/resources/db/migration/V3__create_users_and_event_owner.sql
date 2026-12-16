-- Accounts. Passwords are stored only as BCrypt hashes.

CREATE TABLE users (
    id             BIGSERIAL    PRIMARY KEY,
    email          VARCHAR(254) NOT NULL,
    password_hash  VARCHAR(100) NOT NULL,
    display_name   VARCHAR(100) NOT NULL,
    role           VARCHAR(20)  NOT NULL CHECK (role IN ('ADMIN', 'ORGANIZER', 'FAN')),
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    version        BIGINT       NOT NULL DEFAULT 0
);

-- One account per email, ignoring case (Mariam@x.com and mariam@x.com are the same person).
CREATE UNIQUE INDEX users_email_unique ON users (lower(email));

-- Who organizes each event. Nullable only because events created before accounts existed have no
-- owner; the application always sets it, and only an ADMIN can manage an event without one.
ALTER TABLE events ADD COLUMN organizer_id BIGINT REFERENCES users (id);
CREATE INDEX events_organizer ON events (organizer_id);
