package com.cloudcost.aiusage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "DB_URL=jdbc:h2:mem:ai_analytics;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "DB_USER=sa", "DB_PASSWORD=", "AI_INGESTION_WORKSPACE_ID=analytics-workspace"
})
@AutoConfigureMockMvc
class AiAnalyticsIntegrationTest {
    private static final String READ_TOKEN = UUID.randomUUID().toString().replace("-", "") +
        UUID.randomUUID().toString().replace("-", "");
    private static final String INGESTION_TOKEN = UUID.randomUUID().toString().replace("-", "") +
        UUID.randomUUID().toString().replace("-", "");
    private static final String WORKSPACE = "analytics-workspace";
    private static final Instant EVENT_TIME = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired AiUsageEventRepository events;
    @Autowired AiCostObservationRepository costs;
    @Autowired AiSubscriptionFeeObservationRepository fees;
    @Autowired AiAllowanceObservationRepository allowances;
    @Autowired AiSourceStatusRepository sources;

    @DynamicPropertySource
    static void analyticsAccess(DynamicPropertyRegistry registry) {
        registry.add("cloudcost.ai-usage.analytics-token-sha256", AiAnalyticsIntegrationTest::digest);
    }

    @BeforeEach
    void cleanIsolatedDatabase() {
        costs.deleteAll();
        fees.deleteAll();
        allowances.deleteAll();
        events.deleteAll();
        sources.deleteAll();
    }

    @Test
    void analyticsReadTokenIsIndependentFromTheIngestionToken() throws Exception {
        mvc.perform(get("/api/v1/ai/analytics/summary"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/ai/analytics/summary")
                .header("Authorization", "Bearer " + INGESTION_TOKEN))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/ai/analytics/summary")
                .header("Authorization", "Bearer " + READ_TOKEN))
            .andExpect(status().isOk());
    }

    @Test
    void reportAggregatesWorkspaceScopedUsageAndKeepsCurrenciesAndCostKindsSeparate() throws Exception {
        AiUsageEvent claude = event("anthropic", "claude-code-otel", "claude-sonnet-4-6",
            "10000000-0000-4000-8000-000000000001", 100L, 50L, 30L, 4L, 10L);
        AiUsageEvent gemini = event("google", "gemini-cli-otel", "gemini-2.5-pro",
            "20000000-0000-4000-8000-000000000002", 20L, 5L, 0L, 0L, 2L);
        AiUsageEvent outsideWorkspace = new AiUsageEvent("other-workspace", "openai", "other-source",
            "30000000-0000-4000-8000-000000000003", "other-model", EVENT_TIME, EVENT_TIME,
            900L, 900L, null, null, null, null, AiRequestOutcome.SUCCESS);
        events.saveAll(java.util.List.of(claude, gemini, outsideWorkspace));
        costs.save(new AiCostObservation(WORKSPACE, "anthropic", "claude-code-otel",
            claude.getSourceEventId(), claude.getId(), AiCostKind.ESTIMATED,
            new BigDecimal("0.0012000000"), "USD", null, EVENT_TIME));
        costs.save(new AiCostObservation(WORKSPACE, "google", "gemini-cli-otel",
            gemini.getSourceEventId(), gemini.getId(), AiCostKind.PROVIDER_BILLED,
            new BigDecimal("0.0007000000"), "EUR", null, EVENT_TIME));
        fees.save(new AiSubscriptionFeeObservation(WORKSPACE, "anthropic", "operator-entry",
            "40000000-0000-4000-8000-000000000004", "team", "Team", "monthly",
            new BigDecimal("30.00"), "USD", null, null, EVENT_TIME,
            AiObservationProvenance.USER_REPORTED));
        allowances.save(new AiAllowanceObservation(WORKSPACE, "anthropic", "operator-entry",
            "50000000-0000-4000-8000-000000000005", "monthly", "requests",
            new BigDecimal("100"), new BigDecimal("12"), EVENT_TIME.minusSeconds(60),
            EVENT_TIME.plusSeconds(3600), EVENT_TIME, AiObservationProvenance.USER_REPORTED));
        sources.save(new AiSourceStatus(WORKSPACE, "anthropic", "claude-code-otel", EVENT_TIME, EVENT_TIME));

        mvc.perform(get("/api/v1/ai/analytics/summary")
                .param("from", "2026-12-01").param("to", "2026-12-01").param("timeZone", "UTC")
                .header("Authorization", "Bearer " + READ_TOKEN))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.summary.requestCount").value(2))
            .andExpect(jsonPath("$.summary.activeProviders").value(2))
            .andExpect(jsonPath("$.summary.activeModels").value(2))
            .andExpect(jsonPath("$.summary.inputTokens").value(120))
            .andExpect(jsonPath("$.summary.outputTokens").value(55))
            .andExpect(jsonPath("$.summary.totalTokens").value(175))
            .andExpect(jsonPath("$.summary.cachedInputTokens").value(30))
            .andExpect(jsonPath("$.costs.length()").value(2))
            .andExpect(jsonPath("$.subscriptionFees[0].currency").value("USD"))
            .andExpect(jsonPath("$.subscriptionFees[0].observedAmount").value(30.0))
            .andExpect(jsonPath("$.recentAllowances[0].limitValue").value(100))
            .andExpect(jsonPath("$.sources[0].providerId").value("anthropic"))
            .andExpect(jsonPath("$.daily[0].period").value("2026-12-01"))
            .andExpect(jsonPath("$.monthly[0].period").value("2026-12-01"));
    }

    @Test
    void eventExplorerFiltersPaginatesAndAssociatesCostsWithinTheWorkspace() throws Exception {
        AiUsageEvent claude = event("anthropic", "claude-code-otel", "claude-sonnet-4-6",
            "10000000-0000-4000-8000-000000000011", 7L, 3L, 2L, 0L, 1L);
        event("google", "gemini-cli-otel", "gemini-2.5-pro",
            "20000000-0000-4000-8000-000000000012", 5L, 4L, 0L, 0L, 0L);
        events.saveAll(java.util.List.of(claude,
            event("google", "gemini-cli-otel", "gemini-2.5-pro",
                "20000000-0000-4000-8000-000000000013", 5L, 4L, 0L, 0L, 0L)));
        costs.save(new AiCostObservation(WORKSPACE, "anthropic", "claude-code-otel",
            claude.getSourceEventId(), null, AiCostKind.ESTIMATED,
            new BigDecimal("0.0001"), "USD", null, EVENT_TIME));

        mvc.perform(get("/api/v1/ai/analytics/events")
                .param("from", "2026-12-01").param("to", "2026-12-01")
                .param("providerId", "anthropic").param("modelId", "claude-sonnet-4-6")
                .param("page", "0").param("size", "1")
                .header("Authorization", "Bearer " + READ_TOKEN))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content.length()").value(1))
            .andExpect(jsonPath("$.content[0].costs[0].kind").value("ESTIMATED"))
            .andExpect(jsonPath("$.content[0].costs[0].currency").value("USD"));
    }

    @Test
    void dateRangeValidationAndTimezoneBoundariesAreExplicit() throws Exception {
        event("anthropic", "claude-code-otel", "claude-sonnet-4-6",
            "10000000-0000-4000-8000-000000000021", 1L, 0L, 0L, 0L, 0L);
        mvc.perform(get("/api/v1/ai/analytics/summary")
                .param("from", "2026-12-02").param("to", "2026-12-01")
                .header("Authorization", "Bearer " + READ_TOKEN))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/ai/analytics/summary")
                .param("from", "2026-12-01").param("to", "2026-12-01").param("timeZone", "Not/AZone")
                .header("Authorization", "Bearer " + READ_TOKEN))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/ai/analytics/events").param("size", "101")
                .header("Authorization", "Bearer " + READ_TOKEN))
            .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/ai/analytics/summary")
                .param("from", "2026-11-30").param("to", "2026-11-30")
                .param("timeZone", "America/Los_Angeles")
                .header("Authorization", "Bearer " + READ_TOKEN))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.summary.requestCount").value(1))
            .andExpect(jsonPath("$.daily[0].period").value("2026-11-30"));
    }

    private AiUsageEvent event(String provider, String source, String model, String eventId,
            Long input, Long output, Long cached, Long cacheCreation, Long reasoning) {
        return events.save(new AiUsageEvent(WORKSPACE, provider, source, eventId, model,
            EVENT_TIME, EVENT_TIME, input, output, cached, cacheCreation, reasoning, 250L,
            AiRequestOutcome.SUCCESS));
    }

    private static String digest() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(READ_TOKEN.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
