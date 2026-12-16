package com.tortoise;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.tortoise.security.Actor;
import com.tortoise.support.HttpAuth;
import com.tortoise.support.IntegrationTest;
import com.tortoise.user.Role;
import com.tortoise.user.UserService;

import tools.jackson.databind.json.JsonMapper;

/** The HTTP layer: status codes, headers and the error format, as a logged-in client sees them. */
class ApiTest extends IntegrationTest {

    private static final String DERBY = """
            {"name": "Al Ahly vs Zamalek", "venue": "Cairo International Stadium", "totalSeats": 2,
             "registrationOpensAt": "2027-01-01T10:00:00Z", "registrationClosesAt": "2027-01-02T10:00:00Z",
             "eventStartsAt": "2027-01-10T19:00:00Z", "eventEndsAt": "2027-01-10T21:00:00Z"}""";

    @Autowired
    MockMvc mvc;

    @Autowired
    UserService users;

    @Autowired
    JsonMapper json;

    private HttpAuth auth;
    private String organizerToken;

    @BeforeEach
    void logIn() throws Exception {
        auth = new HttpAuth(mvc, users, json);
        organizerToken = auth.userWithRole("host@example.com", Role.ORGANIZER);
    }

    @Test
    void createReturns201WithLocation() throws Exception {
        mvc.perform(post("/events").header("Authorization", organizerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(DERBY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/events/1"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.organizerId").value(auth.userId(organizerToken)))
                .andExpect(jsonPath("$.seedCommitment").doesNotExist());
    }

    @Test
    void aDuplicateEventIs409() throws Exception {
        mvc.perform(post("/events").header("Authorization", organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content(DERBY));

        mvc.perform(post("/events").header("Authorization", organizerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(DERBY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DUPLICATE_EVENT"));
    }

    @Test
    void settingStatusThroughPatchIsRejectedWithAHint() throws Exception {
        mvc.perform(post("/events").header("Authorization", organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content(DERBY));

        mvc.perform(patch("/events/1").header("Authorization", organizerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("status"));
    }

    /** Was "no X-Fan-Id header → 400". The header is gone: identity now comes only from the token. */
    @Test
    void registeringWithoutLoggingInIs401() throws Exception {
        mvc.perform(post("/events").header("Authorization", organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content(DERBY));
        mvc.perform(post("/events/1/publish").header("Authorization", organizerToken));

        mvc.perform(post("/events/1/entries"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void fullFlowOverHttp() throws Exception {
        mvc.perform(post("/events").header("Authorization", organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content(DERBY));
        mvc.perform(post("/events/1/publish").header("Authorization", organizerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seedCommitment").isString())
                .andExpect(jsonPath("$.revealedSeed").doesNotExist());

        // Tokens live 1 hour, so after each jump in time the clients log in again, as real ones would.
        clock.set(OPENS);
        String mariam = auth.signUpFan("mariam@example.com");
        String omar = auth.signUpFan("omar@example.com");
        String salma = auth.signUpFan("salma@example.com");

        for (String fan : new String[] {mariam, omar, salma}) {
            mvc.perform(post("/events/1/entries").header("Authorization", fan))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("REGISTERED"));
        }
        mvc.perform(post("/events/1/entries").header("Authorization", mariam))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ALREADY_REGISTERED"));

        clock.set(CLOSES);
        organizerToken = auth.login("host@example.com", HttpAuth.PASSWORD);
        mariam = auth.login("mariam@example.com", HttpAuth.PASSWORD);
        mvc.perform(post("/events/1/draw").header("Authorization", organizerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revealedSeed").isString())
                .andExpect(jsonPath("$.entriesByStatus.WON").value(2))
                .andExpect(jsonPath("$.entriesByStatus.WAITLISTED").value(1));

        mvc.perform(get("/events/1/entries/me").header("Authorization", mariam))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fanId").value(Actor.fanIdOf(auth.userId(mariam))))
                .andExpect(jsonPath("$.drawRank").isNumber())
                .andExpect(jsonPath("$.drawScore").isString());
    }

    @Test
    void healthIsUp() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
