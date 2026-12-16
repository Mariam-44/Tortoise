package com.tortoise.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.tortoise.support.TestcontainersConfiguration;

/**
 * Production behind a trusted proxy. The test client connects from loopback, so loopback plays the
 * proxy here. Tomcat then reads the client IP from X-Forwarded-For, taking the rightmost address
 * that isn't a trusted proxy: values a client adds in front of the proxy's own entry are ignored.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "tortoise.expiry.enabled=false",
        "tortoise.jwt.secret=Zx8Qm1vR4tY7uI0oP3aS6dF9gH2jK5lL8zX1cV4bN7m",
        "TORTOISE_FORWARD_HEADERS_STRATEGY=native",
        "TORTOISE_TRUSTED_PROXIES=127\\.0\\.0\\.1|0:0:0:0:0:0:0:1"})
@ActiveProfiles("prod")
@Import(TestcontainersConfiguration.class)
class ForwardedHeadersTrustedProxyTest extends RealHttpLogins {

    @Test
    void realClientsBehindTheProxyEachGetTheirOwnBudget() throws Exception {
        for (int i = 0; i < limits.auth().capacity(); i++) {
            badLoginWithForwardedFor("203.0.113.7");
        }
        assertThat(badLoginWithForwardedFor("203.0.113.7")).isEqualTo(429);

        // Another client behind the same proxy is not affected.
        assertThat(badLoginWithForwardedFor("198.51.100.20")).isEqualTo(401);
    }

    @Test
    void addressesTheClientPutsInFrontOfTheProxysEntryAreIgnored() throws Exception {
        // The client sends "X-Forwarded-For: <fake>"; the proxy appends the real address it saw.
        for (int i = 1; i <= limits.auth().capacity(); i++) {
            assertThat(badLoginWithForwardedFor("6.6.6." + i + ", 203.0.113.7")).isEqualTo(401);
        }

        assertThat(badLoginWithForwardedFor("6.6.6.99, 203.0.113.7")).isEqualTo(429);
    }
}
