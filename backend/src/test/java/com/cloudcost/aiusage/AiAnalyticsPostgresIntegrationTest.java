package com.cloudcost.aiusage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
class AiAnalyticsPostgresIntegrationTest {
    private static final String TOKEN = UUID.randomUUID().toString().replace("-", "") +
        UUID.randomUUID().toString().replace("-", "");
    private static final String WORKSPACE = "postgres-analytics-test";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired MockMvc mvc;
    @Autowired AiUsageEventRepository events;
    @Autowired AiCostObservationRepository costs;
    @Autowired JdbcTemplate jdbc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_USER", POSTGRES::getUsername);
        registry.add("DB_PASSWORD", POSTGRES::getPassword);
        registry.add("cloudcost.ai-usage.workspace-id", () -> WORKSPACE);
        registry.add("cloudcost.ai-usage.analytics-token-sha256", AiAnalyticsPostgresIntegrationTest::digest);
    }

    @BeforeEach
    void clearOnlyDisposableContainer() {
        costs.deleteAll();
        events.deleteAll();
    }

    @Test
    void postgresMigrationAndTimezoneAggregatesWorkWithoutUsingTheDevelopmentDatabase() throws Exception {
        String version = jdbc.queryForObject(
            "select version from flyway_schema_history where success = true order by installed_rank desc limit 1",
            String.class);
        org.junit.jupiter.api.Assertions.assertEquals("2", version);

        Instant eventAt = Instant.parse("2026-12-01T00:30:00Z");
        String eventId = UUID.randomUUID().toString();
        AiUsageEvent event = events.save(new AiUsageEvent(WORKSPACE, "anthropic", "claude-code-otel",
            eventId, "claude-sonnet-4-6", eventAt, eventAt, 40L, 10L, 5L, 0L, 2L, 400L,
            AiRequestOutcome.SUCCESS));
        costs.save(new AiCostObservation(WORKSPACE, "anthropic", "claude-code-otel", eventId,
            event.getId(), AiCostKind.ESTIMATED, new BigDecimal("0.0025"), "USD", null, eventAt));

        mvc.perform(get("/api/v1/ai/analytics/summary")
                .param("from", "2026-11-30").param("to", "2026-11-30")
                .param("timeZone", "America/Los_Angeles")
                .header("Authorization", "Bearer " + TOKEN))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.summary.requestCount").value(1))
            .andExpect(jsonPath("$.daily[0].period").value("2026-11-30"))
            .andExpect(jsonPath("$.costs[0].kind").value("ESTIMATED"))
            .andExpect(jsonPath("$.costs[0].amount").value(0.0025));

        mvc.perform(get("/api/v1/ai/analytics/events")
                .param("from", "2026-11-30").param("to", "2026-11-30")
                .param("timeZone", "America/Los_Angeles").param("providerId", "anthropic")
                .header("Authorization", "Bearer " + TOKEN))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].costs[0].kind").value("ESTIMATED"));
    }

    private static String digest() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(TOKEN.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
