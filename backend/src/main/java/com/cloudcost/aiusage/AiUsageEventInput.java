package com.cloudcost.aiusage;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record AiUsageEventInput(
    @NotNull Instant occurredAt,
    @NotBlank @Pattern(regexp="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}") String eventId,
    @Size(max=160) @Pattern(regexp="[A-Za-z0-9._:/-]+") String modelId,
    @PositiveOrZero Long inputTokens,
    @PositiveOrZero Long outputTokens,
    @PositiveOrZero Long cachedInputTokens,
    @PositiveOrZero Long cacheCreationTokens,
    @PositiveOrZero Long reasoningTokens,
    @PositiveOrZero Long durationMs,
    @NotNull AiRequestOutcome outcome
) {
    @jakarta.validation.constraints.AssertTrue(message="At least one token count is required for a successful request.")
    public boolean isUsageMeaningful() {
        return outcome != AiRequestOutcome.SUCCESS || inputTokens != null || outputTokens != null ||
            cachedInputTokens != null || cacheCreationTokens != null || reasoningTokens != null;
    }
}
