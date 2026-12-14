package com.cloudcost.aiusage;

import java.math.BigDecimal;
import java.time.Instant;

public record AiAllowanceView(String providerId, String sourceId, String windowKind, String unit,
                              BigDecimal limitValue, BigDecimal usedValue, Instant windowStartedAt,
                              Instant resetsAt, Instant observedAt, AiObservationProvenance provenance) {
    static AiAllowanceView from(AiAllowanceObservation observation) {
        return new AiAllowanceView(observation.getProviderId(), observation.getSourceId(),
            observation.getWindowKind(), observation.getUnit(), observation.getLimitValue(),
            observation.getUsedValue(), observation.getWindowStartedAt(), observation.getResetsAt(),
            observation.getObservedAt(), observation.getProvenance());
    }
}
