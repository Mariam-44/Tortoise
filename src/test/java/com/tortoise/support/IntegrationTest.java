package com.tortoise.support;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.tortoise.event.dto.CreateEventRequest;
import com.tortoise.ratelimit.RateLimiter;
import com.tortoise.security.Actor;
import com.tortoise.user.Role;
import com.tortoise.user.UserService;

/**
 * Base for tests that need the whole app and a database. Every subclass shares one Spring context
 * and one PostgreSQL container; each test starts with empty tables and the clock at 2026-12-01.
 * Tests are NOT @Transactional on purpose: the concurrency tests need real commits.
 */
@SpringBootTest(properties = {
        "tortoise.expiry.enabled=false",
        "tortoise.jwt.secret=test-only-secret-that-is-at-least-32-bytes-long"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

    /** Registration window and event dates used by most tests. */
    public static final Instant OPENS = Instant.parse("2027-01-01T10:00:00Z");
    public static final Instant CLOSES = Instant.parse("2027-01-02T10:00:00Z");
    public static final Instant STARTS = Instant.parse("2027-01-10T19:00:00Z");

    @Autowired
    protected MutableClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RateLimiter rateLimiter;

    @Autowired
    private UserService userService;

    /** An ORGANIZER account created fresh for every test; it owns the events the test creates. */
    protected Actor organizer;

    @BeforeEach
    void cleanDatabaseAndClock() {
        jdbc.execute("TRUNCATE entries, events, users RESTART IDENTITY CASCADE");
        clock.reset();
        rateLimiter.reset();
        organizer = new Actor(userService.create("organizer@test.com", "organizer-password", "Organizer",
                Role.ORGANIZER).getId(), Role.ORGANIZER);
    }

    protected static CreateEventRequest eventRequest(String name, int seats) {
        return new CreateEventRequest(name, null, "Cairo International Stadium", seats,
                OPENS, CLOSES, STARTS, STARTS.plusSeconds(2 * 3600));
    }
}
