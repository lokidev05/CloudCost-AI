package com.cloudcost.aiusage;

import java.math.BigDecimal;
import java.time.Instant;

public record AiSubscriptionFeeView(String providerId, String sourceId, String planId, String planName,
                                    String billingPeriod, BigDecimal amount, String currency,
                                    Instant periodStartedAt, Instant periodEndsAt, Instant observedAt,
                                    AiObservationProvenance provenance) {
    static AiSubscriptionFeeView from(AiSubscriptionFeeObservation observation) {
        return new AiSubscriptionFeeView(observation.getProviderId(), observation.getSourceId(),
            observation.getPlanId(), observation.getPlanName(), observation.getBillingPeriod(),
            observation.getAmount(), observation.getCurrency(), observation.getPeriodStartedAt(),
            observation.getPeriodEndsAt(), observation.getObservedAt(), observation.getProvenance());
    }
}
