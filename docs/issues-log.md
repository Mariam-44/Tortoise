# Issues log

Real bugs found while building Tortoise: what we saw, why it happened, how it was fixed, and what it taught.

---

## 1. Parallel creates all passed the duplicate check

**Symptom:** 50 parallel `POST /events` with the same name, venue and day created up to 50 events.
A race test failed in all 10 rounds.

**Cause:** check-then-act. The service asked "does a duplicate exist?" and then saved. Between the
check and the save, every other thread did the same check, saw nothing, and saved too.

**Fix:** make the check and the write one atomic step. First with `ConcurrentHashMap.putIfAbsent`
on a slot key, and after the move to PostgreSQL with a partial unique index:
`(lower(name), lower(venue), day) WHERE status <> 'CANCELLED'`.

**Lesson:** a rule that only lives in an `if` is a suggestion. "Only one may exist" belongs in a
unique constraint, and a race test with a start gun is the only way to see the bug.

---

## 2. Editing an event counted it as its own duplicate

**Symptom:** changing only `totalSeats` on an event returned `409 DUPLICATE_EVENT`.

**Cause:** the duplicate check on update compared the event against *all* events, including itself.

**Fix:** exclude the event's own id (and later, let the unique index decide, since an update of the
same row doesn't conflict with itself).

**Lesson:** test the "nothing interesting changed" edit, not only the conflicting one.

---

## 3. Unknown JSON fields were silently ignored

**Symptom:** `PATCH /events/1` with `{"status": "PUBLISHED"}` returned `200`, but nothing changed.
The client believed the event was published.

**Cause:** Jackson ignores unknown properties by default.

**Fix:** `spring.jackson.deserialization.fail-on-unknown-properties=true`, plus a `400` with a hint
that status changes go through `/publish` and `/cancel`.

**Lesson:** a silent success is worse than a loud error.

---

## 4. A registration could be missed by the draw (found in design review)

**Symptom (would have been):** a fan registers a millisecond before the window closes. Their insert
commits *after* the draw has read the entries, so the entry stays `REGISTERED` forever: not a
winner, not on the waitlist.

**Cause:** the time check ("is registration open?") and the draw's read of entries are in different
transactions, with nothing ordering them.

**Fix:** registration reads the event row `FOR SHARE`; the draw locks it `FOR UPDATE`. Registrations
don't block each other, but the draw waits until every in-flight registration has committed.

**Lesson:** two operations separated by a time boundary still need a lock between them. Clocks don't order transactions.

---

## 5. A Windows-only Maven setting would have broken every Linux build

**Symptom (caught before the first push):** `.mvn/jvm.config` contained
`-Djavax.net.ssl.trustStoreType=Windows-ROOT`. On Windows it fixed certificate errors from an
antivirus that inspects HTTPS. On GitHub's Ubuntu runners and in the Linux Docker build, that
certificate store doesn't exist, so `./mvnw` would fail before running a single test.

**Cause:** a fix for one developer's machine was committed into the repository, where it applies to every machine.

**Fix:** removed the file and moved the setting to a per-user environment variable (`MAVEN_OPTS`,
see README Troubleshooting). Verified by running `./mvnw verify` from a clean copy inside a Linux container.

**Lesson:** machine-specific settings belong in the environment, not the repo. Run the build on the
same OS as CI before trusting it.

---

## 6. Two ways around the rate limiter (found in a pre-push security audit)

**Symptom:** live probes against the prod profile showed two bypasses. 12 bad logins to
`/auth/%6Cogin` (an encoded "l") never got a 429, and the same path even issued a token for correct
credentials. 15 bad logins, each with a different made-up `X-Forwarded-For`, never got a 429 either.

**Cause:**
1. The filter compared the raw `getRequestURI()` with `"/auth/login"`, but Spring routes and secures
   requests by the *decoded* path. Two parts of the app disagreed on what the path was.
2. The prod profile set `server.forward-headers-strategy=framework`, which believes `X-Forwarded-For`
   from anyone, and the app was reachable directly. Even behind a proxy, `framework` uses the leftmost
   address, which the client writes.

**Fix:**
1. The filter now uses `PathPatternRequestMatcher`, the same matcher type as `SecurityConfig`.
2. Forwarded headers are off by default. Behind a proxy, `native` (Tomcat RemoteIpValve) believes them
   only from the configured proxy addresses and takes the rightmost address that isn't a proxy.

Tests reproduce both attacks (they failed before the fix): `RateLimitTest` (encoded paths) and
`ForwardedHeaders*Test` (real Tomcat, since MockMvc skips the servlet container where these headers are handled).

**Lesson:** a security check must look at the request the same way the code it protects does. And
any header the client can write is input, not a fact.
