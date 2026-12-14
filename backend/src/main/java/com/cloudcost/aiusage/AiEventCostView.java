package com.cloudcost.aiusage;

import java.math.BigDecimal;
import java.time.Instant;

public record AiEventCostView(AiCostKind kind, BigDecimal amount, String currency, Instant observedAt) {
    static AiEventCostView from(AiCostObservation observation) {
        return new AiEventCostView(observation.getCostKind(), observation.getAmount(),
            observation.getCurrency(), observation.getObservedAt());
    }
}
