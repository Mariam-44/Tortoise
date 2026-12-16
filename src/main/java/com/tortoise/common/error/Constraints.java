package com.tortoise.common.error;

import org.springframework.dao.DataIntegrityViolationException;

/** Tells which database constraint a failed write broke, so we can answer with the right error. */
public final class Constraints {

    private Constraints() {
    }

    public static boolean violated(DataIntegrityViolationException ex, String constraintName) {
        String message = ex.getMostSpecificCause().getMessage();
        return message != null && message.contains(constraintName);
    }
}
