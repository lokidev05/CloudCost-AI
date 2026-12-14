package com.cloudcost.aiusage;

public record AiUsageGroup(String key, long requestCount, Long inputTokens, Long outputTokens,
                           Long cachedInputTokens, Long cacheCreationTokens, Long reasoningTokens) {
    public AiUsageGroup {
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
