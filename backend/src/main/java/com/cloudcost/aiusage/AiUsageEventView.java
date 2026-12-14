package com.cloudcost.aiusage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AiUsageEventView(UUID id, String providerId, String sourceId, String modelId, Instant occurredAt,
                              Long inputTokens, Long outputTokens, Long cachedInputTokens,
                              Long cacheCreationTokens, Long reasoningTokens, Long durationMs,
                              AiRequestOutcome outcome, List<AiEventCostView> costs) {
    static AiUsageEventView from(AiUsageEvent event, List<AiEventCostView> costs) {
        return new AiUsageEventView(event.getId(), event.getProviderId(), event.getSourceId(),
            event.getModelId(), event.getOccurredAt(), event.getInputTokens(), event.getOutputTokens(),
            event.getCachedInputTokens(), event.getCacheCreationTokens(), event.getReasoningTokens(),
            event.getDurationMs(), event.getOutcome(), costs);
    }
}
