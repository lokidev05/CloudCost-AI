package com.cloudcost.aiusage;

public record AiUsageSummary(long requestCount, long activeProviders, long activeModels, long totalTokens,
                             long inputTokens, long outputTokens, long cachedInputTokens,
                             long cacheCreationTokens, long reasoningTokens) {}
