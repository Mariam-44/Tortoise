# 002: Commit-reveal draw

**Status:** Accepted

## Context

Tortoise's promise is that winners are chosen fairly, and that fans don't have to *trust* us on it:
they can check. A plain `Collections.shuffle()` on the server is fair only if you believe the
operator. They could re-run it until a friend wins, or quietly pick the winners.

We need a draw that:

- doesn't depend on arrival order, speed or retries (no reason to stampede at opening time),
- gives each entry an equal chance,
- can be checked by anyone after the fact, using public data only.

## Options

| Option | Fair? | Checkable by fans? | Notes |
|---|---|---|---|
| `shuffle()` with `SecureRandom` | Yes, if you trust us | No | Simple, but "trust me" |
| First-come-first-served | No: rewards bots and fast connections | Yes | What Tortoise exists to replace |
| **Commit-reveal with a hash** | Yes | **Yes** | Small amount of code, no third party |
| Public randomness beacon (drand) | Yes | Yes | Even we can't know the result early; needs an external dependency |

## Decision

**Commit-reveal**, implemented in `FairDraw` as pure functions:

1. **Publish:** pick `seed` = 32 bytes from `SecureRandom`. Publish `commitment = sha256(seed)` and keep the seed secret.
2. **Draw** (only after registration closes): `score(fan) = sha256(seed + ":" + fanId)`. Sort by score
   (ties broken by fan id, practically never needed). Ranks `1..totalSeats` win; the rest are waitlisted in rank order.
3. **Reveal:** publish the seed. Anyone can check `sha256(seed) == commitment` and recompute any score.

Before drawing, the service re-checks that the stored seed still matches the commitment, and refuses
to draw if it doesn't.

## Consequences

- ✅ Rank depends only on the seed and the fan id, so registering early or many times gives no advantage.
- ✅ Fans can verify the draw with any SHA-256 tool. `DrawFlowTest` does exactly this from public data.
- ✅ The waitlist order comes from the same ranking, so promotions are fair too.
- ⚠️ **We know the seed before registration closes.** A dishonest operator could compute scores for
  made-up fan ids and register the ones that would win. The planned fix: derive the final seed from
  our committed seed **plus a drand beacon round that is published after registration closes**.
  Nobody, including us, can know that value in advance.
- ⚠️ The secret seed sits in the database until the draw. Anyone with database read access could see
  it early. Acceptable for now; the beacon fix removes this risk as well.
- ⚠️ "One entry per fan id" is only as strong as the identity behind the id. Today it's a header;
  next it comes from a JWT, and later from a verified phone number or national id.
