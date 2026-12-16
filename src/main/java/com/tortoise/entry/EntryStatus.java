package com.tortoise.entry;

/**
 * <pre>
 * REGISTERED ──draw──► WON ──confirm──► CONFIRMED
 *     │                 │
 *     │                 └──deadline passes──► EXPIRED   (the seat goes to the waitlist)
 *     └──draw──► WAITLISTED ──a seat frees up──► WON
 * </pre>
 */
public enum EntryStatus {
    REGISTERED,
    WON,
    WAITLISTED,
    CONFIRMED,
    EXPIRED
}
