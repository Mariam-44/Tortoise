package com.tortoise.ratelimit;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.tortoise.support.TestcontainersConfiguration;

/**
 * Half-configured: forwarded headers switched on, but no trusted proxy listed. The headers must still
 * be ignored, so the same "rotate X-Forwarded-For" attack fails (test inherited from the parent).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "tortoise.expiry.enabled=false",
        "tortoise.jwt.secret=Zx8Qm1vR4tY7uI0oP3aS6dF9gH2jK5lL8zX1cV4bN7m",
        "TORTOISE_FORWARD_HEADERS_STRATEGY=native"})
@ActiveProfiles("prod")
@Import(TestcontainersConfiguration.class)
class ForwardedHeadersNativeWithoutProxiesTest extends ForwardedHeadersUntrustedTest {
}
