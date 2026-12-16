package com.tortoise.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.tortoise.user.Role;
import com.tortoise.user.UserService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Creates accounts and logs in over HTTP, the way a real client does. */
public final class HttpAuth {

    public static final String PASSWORD = "correct-horse-battery";

    private final MockMvc mvc;
    private final UserService users;
    private final JsonMapper json;

    public HttpAuth(MockMvc mvc, UserService users, JsonMapper json) {
        this.mvc = mvc;
        this.users = users;
        this.json = json;
    }

    /** Signs up through the API (always a FAN) and returns the Bearer header value. */
    public String signUpFan(String email) throws Exception {
        MvcResult result = mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new java.util.LinkedHashMap<>(java.util.Map.of(
                                "email", email, "password", PASSWORD, "displayName", "Test User")))))
                .andReturn();
        return bearer(result);
    }

    /** Creates a user with any role directly (as an admin would), then logs in through the API. */
    public String userWithRole(String email, Role role) throws Exception {
        users.create(email, PASSWORD, "Test " + role, role);
        return login(email, PASSWORD);
    }

    public String login(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("email", email, "password", password))))
                .andReturn();
        return bearer(result);
    }

    public long userId(String bearer) throws Exception {
        String token = bearer.substring("Bearer ".length());
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        return Long.parseLong(json.readTree(payload).get("sub").asString());
    }

    private String bearer(MvcResult result) throws Exception {
        if (result.getResponse().getStatus() >= 300) {
            throw new IllegalStateException("Auth failed: " + result.getResponse().getContentAsString());
        }
        JsonNode body = json.readTree(result.getResponse().getContentAsString());
        return "Bearer " + body.get("accessToken").asString();
    }
}
