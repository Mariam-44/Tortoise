package com.tortoise.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tortoise.support.HttpAuth;
import com.tortoise.support.IntegrationTest;
import com.tortoise.user.Role;
import com.tortoise.user.UserService;

import tools.jackson.databind.json.JsonMapper;

/** Who may do what: roles at the URL level, ownership in the services. Every check over real HTTP. */
class AuthorizationTest extends IntegrationTest {

    private static final String DERBY = """
            {"name": "Al Ahly vs Zamalek", "venue": "Cairo International Stadium", "totalSeats": 1,
             "registrationOpensAt": "2027-01-01T10:00:00Z", "registrationClosesAt": "2027-01-02T10:00:00Z",
             "eventStartsAt": "2027-01-10T19:00:00Z", "eventEndsAt": "2027-01-10T21:00:00Z"}""";

    @Autowired
    MockMvc mvc;

    @Autowired
    UserService users;

    @Autowired
    JsonMapper json;

    private HttpAuth auth;
    private String owner;
    private String otherOrganizer;
    private String admin;
    private String fan;

    @BeforeEach
    void accounts() throws Exception {
        auth = new HttpAuth(mvc, users, json);
        owner = auth.userWithRole("owner@example.com", Role.ORGANIZER);
        otherOrganizer = auth.userWithRole("rival@example.com", Role.ORGANIZER);
        admin = auth.userWithRole("admin@example.com", Role.ADMIN);
        fan = auth.signUpFan("fan@example.com");
    }

    // ---- public reads ----

    @Test
    void anyoneCanBrowseEventsWithoutLoggingIn() throws Exception {
        createEvent(owner);

        mvc.perform(get("/events")).andExpect(status().isOk());
        mvc.perform(get("/events/1")).andExpect(status().isOk());
        mvc.perform(get("/events/1/draw")).andExpect(status().isOk());
    }

    // ---- creating events ----

    @Test
    void anonymousUsersCantCreateEvents() throws Exception {
        mvc.perform(json(post("/events"), null)).andExpect(status().isUnauthorized());
    }

    @Test
    void fansCantCreateEvents() throws Exception {
        mvc.perform(json(post("/events"), fan))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void organizersAndAdminsCanCreateEvents() throws Exception {
        mvc.perform(json(post("/events"), owner)).andExpect(status().isCreated());
        mvc.perform(post("/events").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(DERBY.replace("Al Ahly", "Pyramids"))).andExpect(status().isCreated());
    }

    // ---- ownership ----

    @Test
    void anotherOrganizerCantTouchMyEvent() throws Exception {
        createEvent(owner);

        expectForbidden(mvc.perform(patch("/events/1").header("Authorization", otherOrganizer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"hijacked\"}")));
        expectForbidden(mvc.perform(post("/events/1/publish").header("Authorization", otherOrganizer)));
        expectForbidden(mvc.perform(post("/events/1/cancel").header("Authorization", otherOrganizer)));
        mvc.perform(get("/events/1")).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.description").doesNotExist());
    }

    @Test
    void anotherOrganizerCantRunMyDraw() throws Exception {
        createEvent(owner);
        mvc.perform(post("/events/1/publish").header("Authorization", owner)).andExpect(status().isOk());
        moveClockAndLogInAgain(CLOSES);

        expectForbidden(mvc.perform(post("/events/1/draw").header("Authorization", otherOrganizer)));
        mvc.perform(get("/events/1")).andExpect(jsonPath("$.status").value("PUBLISHED"));
    }

    @Test
    void fansCantManageEvents() throws Exception {
        createEvent(owner);

        expectForbidden(mvc.perform(post("/events/1/publish").header("Authorization", fan)));
        expectForbidden(mvc.perform(post("/events/1/draw").header("Authorization", fan)));
    }

    @Test
    void theOwnerCanManageTheirEvent() throws Exception {
        createEvent(owner);

        mvc.perform(patch("/events/1").header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"Gates open 17:00\"}")).andExpect(status().isOk());
        mvc.perform(post("/events/1/publish").header("Authorization", owner)).andExpect(status().isOk());
    }

    @Test
    void anAdminCanManageAnyEvent() throws Exception {
        createEvent(owner);

        mvc.perform(post("/events/1/publish").header("Authorization", admin)).andExpect(status().isOk());
        moveClockAndLogInAgain(CLOSES);
        mvc.perform(post("/events/1/draw").header("Authorization", admin)).andExpect(status().isOk());
    }

    // ---- entries ----

    @Test
    void onlyFansCanEnterDraws() throws Exception {
        createEvent(owner);
        mvc.perform(post("/events/1/publish").header("Authorization", owner));
        moveClockAndLogInAgain(OPENS);

        expectForbidden(mvc.perform(post("/events/1/entries").header("Authorization", owner)));
        expectForbidden(mvc.perform(post("/events/1/entries").header("Authorization", admin)));
        mvc.perform(post("/events/1/entries").header("Authorization", fan)).andExpect(status().isCreated());
    }

    @Test
    void aFanOnlyEverSeesTheirOwnEntry() throws Exception {
        createEvent(owner);
        mvc.perform(post("/events/1/publish").header("Authorization", owner));
        moveClockAndLogInAgain(OPENS);
        mvc.perform(post("/events/1/entries").header("Authorization", fan)).andExpect(status().isCreated());
        String otherFan = auth.signUpFan("other@example.com");

        // The other fan has no entry, and there is no way to ask for someone else's.
        mvc.perform(get("/events/1/entries/me").header("Authorization", otherFan))
                .andExpect(status().isNotFound());
        mvc.perform(post("/events/1/entries/me/confirm").header("Authorization", otherFan))
                .andExpect(status().isNotFound());
        mvc.perform(get("/events/1/entries/me").header("Authorization", fan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fanId").value(Actor.fanIdOf(auth.userId(fan))));
    }

    // ---- admin ----

    @Test
    void onlyAdminsCanListUsersOrChangeRoles() throws Exception {
        long fanId = auth.userId(fan);

        expectForbidden(mvc.perform(get("/admin/users").header("Authorization", owner)));
        expectForbidden(mvc.perform(patch("/admin/users/" + fanId + "/role").header("Authorization", fan)
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}")));

        mvc.perform(get("/admin/users").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
    }

    @Test
    void anAdminCanPromoteAFanToOrganizerAndItAppliesFromTheNextLogin() throws Exception {
        long fanId = auth.userId(fan);

        mvc.perform(patch("/admin/users/" + fanId + "/role").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ORGANIZER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORGANIZER"));

        String freshToken = auth.login("fan@example.com", HttpAuth.PASSWORD);
        mvc.perform(json(post("/events"), freshToken)).andExpect(status().isCreated());
    }

    @Test
    void anAdminCantChangeTheirOwnRole() throws Exception {
        mvc.perform(patch("/admin/users/" + auth.userId(admin) + "/role").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"FAN\"}"))
                .andExpect(status().isConflict());
    }

    /** Tokens live 1 hour. After the test clock jumps ahead, everyone logs in again. */
    private void moveClockAndLogInAgain(java.time.Instant when) throws Exception {
        clock.set(when);
        owner = auth.login("owner@example.com", HttpAuth.PASSWORD);
        otherOrganizer = auth.login("rival@example.com", HttpAuth.PASSWORD);
        admin = auth.login("admin@example.com", HttpAuth.PASSWORD);
        fan = auth.login("fan@example.com", HttpAuth.PASSWORD);
    }

    private void createEvent(String token) throws Exception {
        mvc.perform(json(post("/events"), token)).andExpect(status().isCreated());
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String token) {
        if (token != null) {
            request.header("Authorization", token);
        }
        return request.contentType(MediaType.APPLICATION_JSON).content(DERBY);
    }

    private static void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }
}
