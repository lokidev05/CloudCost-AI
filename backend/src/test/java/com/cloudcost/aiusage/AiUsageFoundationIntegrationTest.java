package com.cloudcost.aiusage;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.time.Instant;
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={
    "DB_URL=jdbc:h2:mem:ai_usage_foundation;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "DB_USER=sa","DB_PASSWORD=",
    "AI_INGESTION_WORKSPACE_ID=phase1-workspace"
})
@AutoConfigureMockMvc
class AiUsageFoundationIntegrationTest {
    private static final String TEST_TOKEN="phase1-integration-test-long-random-looking-token";
    @Autowired MockMvc mvc;
    @Autowired AiUsageEventRepository events;
    @Autowired AiCostObservationRepository costs;
    @Autowired AiAllowanceObservationRepository allowances;
    @Autowired AiSubscriptionFeeObservationRepository subscriptionFees;
    @Autowired AiPricingSnapshotRepository pricingSnapshots;

    @DynamicPropertySource
    static void authProperties(DynamicPropertyRegistry registry) {
        registry.add("cloudcost.ai-usage.ingestion-token-sha256", AiUsageFoundationIntegrationTest::testTokenDigest);
    }

    private static String testTokenDigest() {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(TEST_TOKEN.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    @Test void allAiRoutesRequireTheConfiguredBearerToken() throws Exception {
        mvc.perform(get("/api/v1/ai/sources")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/ai/usage-events/batch").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/ai/sources").header("Authorization","Bearer "+TEST_TOKEN))
            .andExpect(status().isOk());
    }

    @Test void acceptsClaudeCodeSourceReportedEstimatedCostWithoutPricingSnapshot() throws Exception {
        String json="""
            {"providerId":"anthropic","sourceId":"claude-code-otel","observations":[
              {"observedAt":"2026-12-09T12:00:00Z","observationId":"%s","kind":"ESTIMATED",
               "amount":0.00014,"currency":"USD"}]}
            """.formatted(UUID.randomUUID());
        mvc.perform(post("/api/v1/ai/cost-observations/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(json))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(1))
            .andExpect(jsonPath("$.duplicates").value(0));
        mvc.perform(post("/api/v1/ai/cost-observations/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(json))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(0))
            .andExpect(jsonPath("$.duplicates").value(1));
    }

    @Test void ingestionIsValidatedIdempotentWorkspaceScopedAndKeepsCostClassesSeparate() throws Exception {
        String eventId=UUID.randomUUID().toString();
        String eventJson="""
            {"providerId":"anthropic","sourceId":"approved-collector","workspaceId":"attacker-workspace","events":[
              {"occurredAt":"%s","eventId":"%s","modelId":"model-test","inputTokens":100,
               "outputTokens":20,"cachedInputTokens":30,"cacheCreationTokens":5,"reasoningTokens":2,
               "durationMs":250,"outcome":"SUCCESS"}]}
            """.formatted(Instant.now().toString(),eventId);
        mvc.perform(post("/api/v1/ai/usage-events/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(eventJson))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(1)).andExpect(jsonPath("$.duplicates").value(0));
        mvc.perform(post("/api/v1/ai/usage-events/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(eventJson))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(0)).andExpect(jsonPath("$.duplicates").value(1));

        UUID pricingId=UUID.randomUUID();
        String pricingJson="""
            {"providerId":"anthropic","sourceId":"price-catalog","snapshots":[
              {"snapshotId":"%s","modelId":"model-test","tokenCategory":"input","unitPrice":3.0,
               "pricingUnit":"PER_1M_TOKENS","currency":"usd","effectiveFrom":"2026-12-01T00:00:00Z",
               "sourceReference":"https://provider.example/pricing","observedAt":"%s"}]}
            """.formatted(pricingId,Instant.now());
        mvc.perform(post("/api/v1/ai/pricing-snapshots/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(pricingJson))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(1));
        String estimatedWithoutSnapshot="""
            {"providerId":"anthropic","sourceId":"approved-collector","observations":[
              {"observedAt":"%s","observationId":"%s","kind":"ESTIMATED","amount":0.01,"currency":"USD"}]}
            """.formatted(Instant.now(),UUID.randomUUID());
        mvc.perform(post("/api/v1/ai/cost-observations/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(estimatedWithoutSnapshot))
            .andExpect(status().isBadRequest());

        String invalid="""
            {"providerId":"anthropic","sourceId":"collector","events":[
              {"occurredAt":"2026-01-01T00:00:00Z","eventId":"not-a-uuid","inputTokens":-1,"outcome":"SUCCESS"}]}
            """;
        mvc.perform(post("/api/v1/ai/usage-events/batch").header("Authorization","Bearer phase1-integration-test-long-random-looking-token")
                .contentType(MediaType.APPLICATION_JSON).content(invalid)).andExpect(status().isBadRequest());

        String costJson="""
            {"providerId":"anthropic","sourceId":"approved-collector","observations":[
              {"observedAt":"%s","observationId":"%s","kind":"PROVIDER_BILLED","amount":0.0042,
               "currency":"usd","usageEventId":"%s"}]}
            """.formatted(Instant.now(),UUID.randomUUID(),events.findAll().stream().filter(e->e.getWorkspaceId().equals("phase1-workspace")).findFirst().orElseThrow().getId());
        mvc.perform(post("/api/v1/ai/cost-observations/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(costJson))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(1));

        String estimatedCostJson="""
            {"providerId":"anthropic","sourceId":"price-catalog","observations":[
              {"observedAt":"%s","observationId":"%s","kind":"ESTIMATED","amount":0.00036,
               "currency":"usd","pricingSnapshotId":"%s"}]}
            """.formatted(Instant.now(),UUID.randomUUID(),pricingId);
        mvc.perform(post("/api/v1/ai/cost-observations/batch").header("Authorization","Bearer phase1-integration-test-long-random-looking-token")
                .contentType(MediaType.APPLICATION_JSON).content(estimatedCostJson))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(1));

        String allowanceJson="""
            {"providerId":"anthropic","sourceId":"operator-entry","observations":[
              {"observedAt":"%s","observationId":"%s","windowKind":"weekly","unit":"requests",
               "limitValue":100,"usedValue":35,"resetsAt":"%s","provenance":"USER_REPORTED"}]}
            """.formatted(Instant.now(),UUID.randomUUID(),Instant.now().plusSeconds(3600));
        mvc.perform(post("/api/v1/ai/allowance-observations/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(allowanceJson))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(1));

        String feeJson="""
            {"providerId":"anthropic","sourceId":"operator-entry","observations":[
              {"observedAt":"%s","observationId":"%s","planId":"plan-ref","planName":"Team seat",
               "billingPeriod":"monthly","amount":30,"currency":"usd","provenance":"USER_REPORTED"}]}
            """.formatted(Instant.now(),UUID.randomUUID());
        mvc.perform(post("/api/v1/ai/subscription-fee-observations/batch").header("Authorization","Bearer "+TEST_TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(feeJson))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(1));

        mvc.perform(get("/api/v1/ai/sources").header("Authorization","Bearer "+TEST_TOKEN))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].connectionStatus").value("RECEIVING"))
            .andExpect(jsonPath("$[0].providerId").value("anthropic"));
        org.junit.jupiter.api.Assertions.assertEquals(1,events.findAll().stream().filter(e->e.getWorkspaceId().equals("phase1-workspace")).count());
        org.junit.jupiter.api.Assertions.assertTrue(costs.findAll().stream().anyMatch(c->c.getCostKind()==AiCostKind.PROVIDER_BILLED));
        org.junit.jupiter.api.Assertions.assertTrue(costs.findAll().stream().anyMatch(c->c.getCostKind()==AiCostKind.ESTIMATED && c.getPricingSnapshotId()!=null));
        org.junit.jupiter.api.Assertions.assertEquals(1,pricingSnapshots.findAll().stream().filter(p->p.getWorkspaceId().equals("phase1-workspace")).count());
        org.junit.jupiter.api.Assertions.assertTrue(allowances.findAll().stream().anyMatch(a->a.getProvenance()==AiObservationProvenance.USER_REPORTED));
        org.junit.jupiter.api.Assertions.assertTrue(subscriptionFees.findAll().stream().anyMatch(f->f.getAmount().intValue()==30));
    }
}
