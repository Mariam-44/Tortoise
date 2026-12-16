package com.tortoise.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.context.annotation.Configuration;

/** The app must refuse to start with a missing, short or development JWT secret. */
class ConfigSafetyTest {

    @Configuration
    @EnableConfigurationProperties(JwtProperties.class)
    static class JwtConfig {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(JwtConfig.class)
            .withPropertyValues("tortoise.jwt.issuer=tortoise", "tortoise.jwt.access-token-ttl=PT1H");

    @Test
    void aMissingSecretStopsStartup() {
        runner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    void aSecretShorterThan32BytesStopsStartup() {
        runner.withPropertyValues("tortoise.jwt.secret=too-short")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("at least 32 bytes"));
    }

    @Test
    void a32ByteSecretIsAccepted() {
        runner.withPropertyValues("tortoise.jwt.secret=" + "x".repeat(32))
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void productionRejectsTheDevSecret() {
        var dev = new JwtProperties("dev-only-secret-do-not-use-in-production-0123456789", "tortoise", Duration.ofHours(1));

        assertThatThrownBy(() -> ProductionSafetyCheck.check(dev)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void productionAcceptsARealSecret() {
        var real = new JwtProperties("Zx8Qm1vR4tY7uI0oP3aS6dF9gH2jK5lL8zX1cV4bN7m", "tortoise", Duration.ofHours(1));

        assertThatCode(() -> ProductionSafetyCheck.check(real)).doesNotThrowAnyException();
    }
}
