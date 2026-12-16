package com.tortoise.ratelimit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tortoise.support.HttpAuth;
import com.tortoise.support.IntegrationTest;
import com.tortoise.user.Role;
import com.tortoise.user.UserService;

import tools.jackson.databind.json.JsonMapper;

/** Uses the real limits from application.properties: auth 10/min per IP, entries 5/min per user. */
class RateLimitTest extends IntegrationTest {

    private static final String BAD_LOGIN = "{\"email\":\"nobody@example.com\",\"password\":\"guess-guess\"}";

    @Autowired
    MockMvc mvc;

    @Autowired
    UserService users;

    @Autowired
    JsonMapper json;

    @Autowired
    RateLimitProperties limits;

    private HttpAuth auth;

    @BeforeEach
    void setUp() {
        auth = new HttpAuth(mvc, users, json);
    }

    @Test
    void theEleventhLoginAttemptInAMinuteGets429() throws Exception {
        for (int i = 0; i < limits.auth().capacity(); i++) {
            mvc.perform(login("203.0.113.7"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("X-RateLimit-Remaining", String.valueOf(limits.auth().capacity() - 1 - i)));
        }

        mvc.perform(login("203.0.113.7"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.path").value("/auth/login"))
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void signUpAndLoginShareOneBudgetPerIp() throws Exception {
        for (int i = 0; i < limits.auth().capacity(); i++) {
            mvc.perform(login("203.0.113.7"));
        }

        mvc.perform(post("/auth/register").with(fromIp("203.0.113.7")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"correct-horse-battery\",\"displayName\":\"New\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void eachIpHasItsOwnBudget() throws Exception {
        for (int i = 0; i < limits.auth().capacity() + 1; i++) {
            mvc.perform(login("203.0.113.7"));
        }

        mvc.perform(login("198.51.100.20")).andExpect(status().isUnauthorized());
    }

    @Test
    void theBudgetRefillsOverTime() throws Exception {
        for (int i = 0; i < limits.auth().capacity() + 1; i++) {
            mvc.perform(login("203.0.113.7"));
        }
        mvc.perform(login("203.0.113.7")).andExpect(status().isTooManyRequests());

        clock.advance(limits.auth().period());

        mvc.perform(login("203.0.113.7")).andExpect(status().isUnauthorized());
    }

    @Test
    void enteringADrawIsLimitedPerUserNotPerIp() throws Exception {
        String organizerToken = auth.userWithRole("host@example.com", Role.ORGANIZER);
        mvc.perform(post("/events").header("Authorization", organizerToken).contentType(MediaType.APPLICATION_JSON)
                .content(eventJson())).andExpect(status().isCreated());
        mvc.perform(post("/events/1/publish").header("Authorization", organizerToken)).andExpect(status().isOk());
        clock.set(OPENS);
        String bot = auth.signUpFan("bot@example.com");
        String fan = auth.signUpFan("fan@example.com");

        mvc.perform(post("/events/1/entries").header("Authorization", bot)).andExpect(status().isCreated());
        for (int i = 1; i < limits.registration().capacity(); i++) {
            mvc.perform(post("/events/1/entries").header("Authorization", bot)).andExpect(status().isConflict());
        }
        mvc.perform(post("/events/1/entries").header("Authorization", bot))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("RATE_LIMITED"));

        // Same IP, different user: not affected by the bot.
        mvc.perform(post("/events/1/entries").header("Authorization", fan)).andExpect(status().isCreated());
    }

    // --- Regression: URL-encoded paths reach the same handler, so they must hit the same bucket ---
    // URI.create keeps the raw "%6C"; a string template would re-encode it to "%256C".

    @Test
    void anEncodedLoginPathIsLimitedToo() throws Exception {
        for (int i = 0; i < limits.auth().capacity(); i++) {
            mvc.perform(encodedLogin("203.0.113.7")).andExpect(status().isUnauthorized());
        }

        mvc.perform(encodedLogin("203.0.113.7"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("RATE_LIMITED"));
    }

    @Test
    void encodedAndPlainLoginPathsShareOneBudget() throws Exception {
        for (int i = 0; i < limits.auth().capacity(); i++) {
            mvc.perform(login("203.0.113.7"));
        }

        mvc.perform(encodedLogin("203.0.113.7")).andExpect(status().isTooManyRequests());
        mvc.perform(post(URI.create("/auth/%72egister")).with(fromIp("203.0.113.7"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"correct-horse-battery\",\"displayName\":\"New\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void anEncodedEntriesPathIsLimitedToo() throws Exception {
        String organizerToken = auth.userWithRole("host@example.com", Role.ORGANIZER);
        mvc.perform(post("/events").header("Authorization", organizerToken).contentType(MediaType.APPLICATION_JSON)
                .content(eventJson())).andExpect(status().isCreated());
        mvc.perform(post("/events/1/publish").header("Authorization", organizerToken)).andExpect(status().isOk());
        clock.set(OPENS);
        String bot = auth.signUpFan("bot@example.com");

        mvc.perform(post(URI.create("/events/1/%65ntries")).header("Authorization", bot)).andExpect(status().isCreated());
        for (int i = 1; i < limits.registration().capacity(); i++) {
            mvc.perform(post(URI.create("/events/1/%65ntries")).header("Authorization", bot))
                    .andExpect(status().isConflict());
        }
        mvc.perform(post(URI.create("/events/1/%65ntries")).header("Authorization", bot))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void readsAreNotLimited() throws Exception {
        for (int i = 0; i < 30; i++) {
            mvc.perform(get("/events")).andExpect(status().isOk());
        }
    }

    private MockHttpServletRequestBuilder login(String ip) {
        return post("/auth/login").with(fromIp(ip)).contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN);
    }

    /** "/auth/login" with the "l" percent-encoded. Spring decodes it and routes it to the login handler. */
    private MockHttpServletRequestBuilder encodedLogin(String ip) {
        return post(URI.create("/auth/%6Cogin")).with(fromIp(ip)).contentType(MediaType.APPLICATION_JSON).content(BAD_LOGIN);
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private static String eventJson() {
        return """
                {"name": "Al Ahly vs Zamalek", "venue": "Cairo International Stadium", "totalSeats": 2,
                 "registrationOpensAt": "2027-01-01T10:00:00Z", "registrationClosesAt": "2027-01-02T10:00:00Z",
                 "eventStartsAt": "2027-01-10T19:00:00Z", "eventEndsAt": "2027-01-10T21:00:00Z"}""";
    }

}
