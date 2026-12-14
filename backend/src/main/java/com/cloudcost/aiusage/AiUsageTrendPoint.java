package com.cloudcost.aiusage;

import java.time.LocalDate;

public record AiUsageTrendPoint(LocalDate period, long requestCount, Long inputTokens, Long outputTokens,
                                Long cachedInputTokens, Long cacheCreationTokens, Long reasoningTokens) {
    public AiUsageTrendPoint {
        inputTokens = value(inputTokens);
        outputTokens = value(outputTokens);
        cachedInputTokens = value(cachedInputTokens);
        cacheCreationTokens = value(cacheCreationTokens);
        reasoningTokens = value(reasoningTokens);
    }

    public long totalTokens() {
        return inputTokens + outputTokens;
    }

    private static long value(Long value) {
        return value == null ? 0 : value;
    }
}
