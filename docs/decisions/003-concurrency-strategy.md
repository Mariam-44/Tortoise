# 003: Concurrency strategy

**Status:** Accepted

## Context

An on-sale is a concurrency problem: thousands of requests touching the same few rows in the same
second. In the first, in-memory version of Tortoise, a "check, then save" duplicate check let 50
parallel creates of the same event all succeed (see the [issues log](../issues-log.md)). Moving to
PostgreSQL, we chose a guard for each race on purpose, instead of hoping `@Transactional` alone covers it.

`@Transactional` gives atomicity: all or nothing. It does **not** stop two transactions from reading
the same old value and both acting on it. That needs a constraint or a lock.

## Options

| Tool | How it works | Good for |
|---|---|---|
| Unique constraint / index | The database checks and inserts in one step | "Only one X may exist" |
| Optimistic locking (`@Version`) | `UPDATE ... WHERE version = ?`; 0 rows → conflict | Rare conflicts, where users can just retry |
| Pessimistic `FOR UPDATE` | Lock the row; others wait | Must-happen-once actions on a hot row |
| `FOR SHARE` | Many readers together; blocks `FOR UPDATE` | Let many writers proceed but keep one "closer" out |
| `SERIALIZABLE` isolation | DB aborts conflicting transactions | Broad safety, but every caller needs retry logic |

## Decision

| Race | Guard | Why this one |
|---|---|---|
| Same fan registers twice | `UNIQUE (event_id, fan_id)` | A constraint can't be bypassed by any code path |
| Duplicate active event | Partial unique index on `lower(name), lower(venue), day` where not cancelled | Same, and cancelled events free the slot |
| Two draws at once | `FOR UPDATE` on the event row, then check `status` | The draw must happen exactly once; waiting is fine |
| Registration vs draw | Registration holds `FOR SHARE` on the event; the draw takes `FOR UPDATE` | Registrations don't block each other, but the draw waits until all in-flight ones commit, so none is skipped |
| Confirm vs expiry job | Both lock the entry row; the deadline is checked under the lock | Exactly one of them wins, decided by the clock, not by timing |
| Expiry job on two instances | `FOR UPDATE` on the event before promoting | One waitlisted fan can't be promoted twice |
| Organizer edits | `@Version` on `Event` → `409 CONCURRENT_UPDATE` | Conflicts are rare; a clear "reload and retry" beats blocking |

We stay on PostgreSQL's default `READ COMMITTED` isolation and use the targeted guards above.

## Consequences

- ✅ Each tested guard fires 20–50 threads through a start gun against real PostgreSQL. The draw lock
  was checked by removing it and watching its test fail.
- ✅ The hot path (registration) takes only a shared lock, so fans don't queue behind each other.
- ⚠️ The draw locks the event row while it ranks all entries. For 200,000 entries that's seconds, and
  registration is already closed by then, so nobody waits. A much bigger draw would rank in batches.
- ⚠️ `FOR SHARE` during registration means the draw waits for in-flight registrations. That's intended.
