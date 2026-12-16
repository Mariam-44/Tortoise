package com.tortoise.security;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Runs only in production and stops startup if a development value slipped through,
 * e.g. someone copied the dev JWT key into the production environment.
 */
@Component
@Profile("prod")
class ProductionSafetyCheck {

    static final String DEV_SECRET_MARKER = "dev-only";

    ProductionSafetyCheck(JwtProperties jwt) {
        check(jwt);
    }

    static void check(JwtProperties jwt) {
        if (jwt.secret().contains(DEV_SECRET_MARKER) || jwt.secret().contains("test-only")) {
            throw new IllegalStateException(
                    "Refusing to start in production with a development JWT secret. Set TORTOISE_JWT_SECRET to a random value");
        }
    }
}
