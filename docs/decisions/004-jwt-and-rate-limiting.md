# 004: Stateless JWT and in-memory rate limits

**Status:** Accepted

## Context

Until now, fans identified themselves with an `X-Fan-Id` header that any client could set to anything.
That made "one entry per person" and "only the organizer can draw" meaningless. We need real accounts,
roles (FAN, ORGANIZER, ADMIN), ownership checks, and protection for the endpoints bots attack:
login (password guessing), sign-up (mass accounts), and entering draws.

Constraints: one deployable service, no new infrastructure if we can avoid it, and nothing a reviewer
would call "rolled our own crypto".

## Options

**Authentication**

| Option | Pros | Cons |
|---|---|---|
| Server sessions (cookie) | Easy revocation | State on the server or a shared store; CSRF to handle |
| **Stateless JWT, HS256, Spring resource server** | No session store; standard, well-tested validation (Nimbus) | Can't revoke a token before it expires |
| External identity provider (Keycloak) | Full features (MFA, refresh, revocation) | Another service to run; too much for this stage |
| Hand-written JWT parsing (jjwt + custom filter) | Full control | More code, more ways to get validation wrong |

**Rate limiting**

| Option | Pros | Cons |
|---|---|---|
| **Bucket4j in memory + Caffeine** | No infrastructure; precise token bucket; bounded memory | Per instance |
| Bucket4j + Redis | Shared across instances | Needs Redis |
| Reverse proxy limits (nginx) | Outside the app | Can't key by user id from the token; not testable in our suite |

## Decision

- **Stateless JWTs** signed with HS256, issued by our `JwtService` and validated by Spring Security's
  OAuth2 resource server (signature, `iss`, `exp`, with the app `Clock` so tests can expire tokens).
  1-hour lifetime. BCrypt for passwords. The secret comes from `TORTOISE_JWT_SECRET`, must be 32+ bytes,
  and the prod profile refuses the public dev key.
- **Roles in the URL rules, ownership in the services.** URL rules can say "ORGANIZER only" but not
  "only the organizer *of this event*". The services check that with the loaded event (`Actor.canManageEventOwnedBy`).
- **The fan id comes from the token** (`user-<id>`), so the old header is gone and nobody can act as someone else.
- **Bucket4j token buckets in memory**: login + sign-up share 10/min per IP; entering a draw 5/min per user.
  `429` with `Retry-After`. The filter runs after the token is read (so it can key by user) and
  before the access rules.

## Consequences

- ✅ No session store, no new services. Validation is library code, not ours.
- ✅ Every rule has a test over real HTTP: tampered, foreign-key and expired tokens; each role against
  each action; ownership; 429s and refills.
- ⚠️ A token stays valid until it expires (1 hour), even after a role change or a "logout". Next step:
  short access tokens plus server-side refresh tokens.
- ⚠️ Rate limits count per instance. Running several instances needs the Redis backend (a small change:
  same Bucket4j API, different bucket store).
- ⚠️ Per-IP limits can hit many honest users behind one NAT (a university, a mobile carrier). The limits
  are configurable.
- 🔒 **Which IP counts.** By default the TCP peer address; `X-Forwarded-For` is ignored, because any client
  can send it. Behind a proxy, the operator lists the proxy addresses (`TORTOISE_TRUSTED_PROXIES`) and
  switches on Tomcat's `native` handling (RemoteIpValve). It believes the header only from those addresses,
  and takes the rightmost entry that isn't a proxy. We rejected Spring's `framework` strategy: it believes
  any sender and uses the leftmost entry, which the client controls.
- 🔒 **Which path counts.** The filter matches with Spring Security's `PathPatternRequestMatcher` (the
  decoded path, the same matcher type as the security rules), not by comparing the raw URI. Otherwise
  `/auth/%6Cogin` would be routed to login without being counted.
- ⚠️ "One entry per account" isn't "one per person" until identity is verified (phone / national id).
