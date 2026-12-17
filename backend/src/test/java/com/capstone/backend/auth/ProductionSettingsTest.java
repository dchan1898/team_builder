package com.capstone.backend.auth;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionSettingsTest {

    @Test
    void productionSettingsDisableConsoleAndProtectCookies() {
        new ApplicationContextRunner()
            .withInitializer(
                new ConfigDataApplicationContextInitializer()
            )
            .withPropertyValues(
                "spring.profiles.active=local,prod",
                "DB_URL=jdbc:mysql://localhost:3306/test_only",
                "DB_USERNAME=test_only",
                "DB_PASSWORD=test_only",
                "security.allowed-origin=https://frontend.example"
            )
            .withUserConfiguration(
                ConsoleEmailVerificationSender.class
            )
            .run(context -> {
                assertThat(context).hasNotFailed();

                var environment = context.getEnvironment();

                assertThat(environment.getProperty(
                    "spring.jpa.hibernate.ddl-auto"
                )).isEqualTo("validate");

                assertThat(environment.getProperty(
                    "server.servlet.session.cookie.secure",
                    Boolean.class
                )).isTrue();

                assertThat(environment.getProperty(
                    "server.servlet.session.cookie.http-only",
                    Boolean.class
                )).isTrue();

                assertThat(environment.getProperty(
                    "server.servlet.session.cookie.same-site"
                )).isEqualTo("lax");

                assertThat(environment.getProperty(
                    "server.error.include-stacktrace"
                )).isEqualTo("never");

                assertThat(environment.getProperty(
                    "security.allowed-origin"
                )).isEqualTo("https://frontend.example");

                assertThat(environment.getProperty(
                    "app.email-verification.console-enabled",
                    Boolean.class
                )).isFalse();

                assertThat(context).doesNotHaveBean(
                    ConsoleEmailVerificationSender.class
                );
            });
    }
}