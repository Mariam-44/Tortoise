package com.tortoise.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.tortoise.support.TestcontainersConfiguration;

/**
 * The production profile as shipped: no trusted proxy configured, so X-Forwarded-For is ignored and
 * a client can't pick a new "IP" per request to dodge the per-IP login limit.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "tortoise.expiry.enabled=false",
        "tortoise.jwt.secret=Zx8Qm1vR4tY7uI0oP3aS6dF9gH2jK5lL8zX1cV4bN7m"})
@ActiveProfiles("prod")
@Import(TestcontainersConfiguration.class)
class ForwardedHeadersUntrustedTest extends RealHttpLogins {

    @Test
    void aClientCantDodgeTheLoginLimitByRotatingXForwardedFor() throws Exception {
        for (int i = 1; i <= limits.auth().capacity(); i++) {
            assertThat(badLoginWithForwardedFor("10.0.0." + i)).isEqualTo(401);
        }

        assertThat(badLoginWithForwardedFor("10.0.0.99")).isEqualTo(429);
    }
}
