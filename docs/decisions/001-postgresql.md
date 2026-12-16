# 001: PostgreSQL as the database

**Status:** Accepted (Level 2)

## Context

Events live in an in-memory map. A restart wipes them, two servers can't share them, and only our
Java code protects the business rules. We need a real database that keeps data on disk and enforces
our rules itself as the last line of defense.

Two needs are specific to Tortoise:

- **Uniqueness that ignores cancelled events.** Only one *active* event may hold a name + venue + day.
  A cancelled event must free its slot.
- **Strong concurrency guarantees.** Many fans act at the same second (registrations, the draw, seat
  claims), so the database must handle parallel writes safely.

## Options

| Option | Fit for Tortoise |
|---|---|
| **PostgreSQL** | Free and open source. Partial unique indexes (`... WHERE status <> 'CANCELLED'`), `TIMESTAMPTZ` for UTC times, solid transactions and concurrency. Very common in Java backend jobs and supported by every cloud. |
| MySQL | Popular and free, but has no partial indexes, so "unique unless cancelled" needs workarounds (extra columns or triggers). |
| SQL Server | Capable (it even has filtered indexes), but needs paid licenses in production and is mostly found in .NET/Microsoft stacks. |
| MongoDB | Document store. Our data is relational (events → registrations → tickets → users) and needs strict uniqueness and transactions. |
| H2 | Embedded in Java. Fine for quick tests, not a production server. |

## Decision

Use **PostgreSQL**, run locally with Docker during development.

## Consequences

- The `activeSlots` map in `InMemoryEventRepository` is replaced by one partial unique index.
- Rules like `total_seats BETWEEN 1 AND 200000` are enforced twice: in Java (friendly errors) and in
  the database (protection against bugs, scripts and other services).
- Developers need Docker (or a local Postgres) to run the app.
- Some SQL differs from SQL Server, for example `LIMIT/OFFSET` instead of `TOP`/`OFFSET FETCH`, and
  `BIGSERIAL`/`IDENTITY` for ids.
