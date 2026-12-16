package com.tortoise.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    /** No token, or a token that is expired, tampered with or signed by someone else. */
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    /** Logged in, but not allowed: wrong role, or not the owner. */
    FORBIDDEN(HttpStatus.FORBIDDEN),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND),
    EMAIL_TAKEN(HttpStatus.CONFLICT),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    EVENT_NOT_FOUND(HttpStatus.NOT_FOUND),
    ENTRY_NOT_FOUND(HttpStatus.NOT_FOUND),
    DUPLICATE_EVENT(HttpStatus.CONFLICT),
    ALREADY_REGISTERED(HttpStatus.CONFLICT),
    REGISTRATION_CLOSED(HttpStatus.CONFLICT),
    OFFER_EXPIRED(HttpStatus.CONFLICT),
    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT),
    /** Someone else changed the same record between our read and our write (optimistic locking). */
    CONCURRENT_UPDATE(HttpStatus.CONFLICT),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
