package com.tortoise.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * {@code tortoise.jwt.*}. Validated at startup: the app refuses to start with a missing or short
 * secret, instead of running with a weak one.
 *
 * @param secret     HMAC-SHA256 key, at least 32 bytes. Comes from the TORTOISE_JWT_SECRET environment variable.
 * @param issuer     written into every token and required when reading one
 * @param accessTokenTtl how long a token stays valid
 */
@Validated
@ConfigurationProperties("tortoise.jwt")
public record JwtProperties(@NotBlank String secret, @NotBlank String issuer, @NotNull Duration accessTokenTtl) {

    @AssertTrue(message = "tortoise.jwt.secret must be at least 32 bytes (256 bits) for HS256")
    public boolean isSecretLongEnough() {
        return secret != null && secret.getBytes(StandardCharsets.UTF_8).length >= 32;
    }
}
