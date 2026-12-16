package com.tortoise.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.tortoise.support.HttpAuth;
import com.tortoise.support.IntegrationTest;
import com.tortoise.user.UserService;

import tools.jackson.databind.json.JsonMapper;

class AuthTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserService users;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    private HttpAuth auth;

    @BeforeEach
    void setUp() {
        auth = new HttpAuth(mvc, users, json);
    }

    @Test
    void signUpCreatesAFanAndReturnsAToken() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Mariam@Example.com\",\"password\":\"correct-horse-battery\",\"displayName\":\"Mariam\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.role").value("FAN"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void passwordsAreStoredAsBcryptHashesNeverPlainText() throws Exception {
        auth.signUpFan("mariam@example.com");

        String stored = jdbc.queryForObject("select password_hash from users where email = 'mariam@example.com'", String.class);
        assertThat(stored).startsWith("$2a$10$").doesNotContain(HttpAuth.PASSWORD);
    }

    @Test
    void signUpCantChooseARole() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"x@example.com\",\"password\":\"correct-horse-battery\",\"displayName\":\"X\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("role"));
    }

    @Test
    void theSameEmailCantSignUpTwiceIgnoringCase() throws Exception {
        auth.signUpFan("mariam@example.com");

        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"MARIAM@example.com\",\"password\":\"correct-horse-battery\",\"displayName\":\"Mariam\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("EMAIL_TAKEN"));
    }

    @Test
    void weakPasswordsAndBadEmailsAreRejected() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"short\",\"displayName\":\"M\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(3));
    }

    @Test
    void loginWithTheRightPasswordWorks() throws Exception {
        auth.signUpFan("mariam@example.com");

        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"MARIAM@example.com\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString());
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
        auth.signUpFan("mariam@example.com");

        String wrongPassword = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"mariam@example.com\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_CREDENTIALS"))
                .andReturn().getResponse().getContentAsString();
        String unknownEmail = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(json.readTree(wrongPassword).get("message"))
                .isEqualTo(json.readTree(unknownEmail).get("message"));
    }

    @Test
    void meReturnsTheLoggedInUser() throws Exception {
        String token = auth.signUpFan("mariam@example.com");

        mvc.perform(get("/auth/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("mariam@example.com"))
                .andExpect(jsonPath("$.role").value("FAN"));
    }

    @Test
    void noTokenIs401InTheStandardErrorFormat() throws Exception {
        mvc.perform(get("/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.path").value("/auth/me"));
    }

    @Test
    void aTamperedTokenIsRejected() throws Exception {
        String token = auth.signUpFan("mariam@example.com");
        String[] parts = token.substring(7).split("\\.");
        // Swap in a payload claiming another user and the ADMIN role, keep the old signature.
        String forged = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"iss\":\"tortoise\",\"sub\":\"999\",\"role\":\"ADMIN\",\"exp\":4102444800}".getBytes());

        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + parts[0] + "." + forged + "." + parts[2]))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenSignedWithAnotherSecretIsRejected() throws Exception {
        auth.signUpFan("mariam@example.com");
        var otherKey = new SecretKeySpec("some-other-secret-that-is-32-bytes-or-more".getBytes(), "HmacSHA256");
        Instant now = clock.instant();
        String token = new NimbusJwtEncoder(new ImmutableSecret<>(otherKey)).encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("tortoise").subject("1").claim("role", "ADMIN")
                        .issuedAt(now).expiresAt(now.plusSeconds(3600)).build())).getTokenValue();

        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokensExpire() throws Exception {
        String token = auth.signUpFan("mariam@example.com");
        mvc.perform(get("/auth/me").header("Authorization", token)).andExpect(status().isOk());

        clock.advance(Duration.ofHours(1).plusMinutes(2)); // past the 1h lifetime and the 60s allowed clock skew

        mvc.perform(get("/auth/me").header("Authorization", token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }
}
