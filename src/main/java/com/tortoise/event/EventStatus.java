package com.tortoise.event;

/**
 * Lifecycle of an event:
 * <pre>
 * DRAFT ──publish──► PUBLISHED ──draw──► DRAWN
 *   └──────cancel───────┴──► CANCELLED
 * </pre>
 * Whether registration is currently open is computed from the time window, not stored here.
 */
public enum EventStatus {
    DRAFT,
    PUBLISHED,
    DRAWN,
    CANCELLED
}
