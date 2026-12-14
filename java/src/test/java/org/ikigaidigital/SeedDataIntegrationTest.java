package org.ikigaidigital;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

/**
 * Starts the application with its own Flyway settings, seed data included, as it runs outside the tests: the seed
 * loads after the schema and is returned by the API. The background worker is off; this test only reads.
 * Needs Docker; without it the test is reported as skipped rather than failed.
 */
@SpringBootTest(properties = "time-deposits.worker.enabled=false")
@AutoConfigureWebTestClient
@Testcontainers(disabledWithoutDocker = true)
class SeedDataIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.r2dbc.url", () -> "r2dbc:postgresql://%s:%d/%s".formatted(
                postgres.getHost(), postgres.getFirstMappedPort(), postgres.getDatabaseName()));
        registry.add("spring.r2dbc.username", postgres::getUsername);
        registry.add("spring.r2dbc.password", postgres::getPassword);
        registry.add("spring.flyway.url", postgres::getJdbcUrl);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
    }

    @Autowired
    private WebTestClient client;

    @Test
    void theSeedDataIsLoadedAndReturnedByTheApi() {
        client.get().uri("/time-deposits").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[*].id").isEqualTo(List.of(1, 2, 3, 4, 5))
                .jsonPath("$[*].planType").isEqualTo(List.of("basic", "student", "premium", "basic", "gold"))
                .jsonPath("$[0].withdrawals[*].id").isEqualTo(List.of(1))
                .jsonPath("$[2].withdrawals[*].id").isEqualTo(List.of(2, 3));
    }
}
