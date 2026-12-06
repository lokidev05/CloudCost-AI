package com.cloudcost.cloud;

import java.time.LocalDate;

/** Date bounds are start inclusive and end exclusive, matching Cost Explorer. */
public record BillingQuery(LocalDate startInclusive, LocalDate endExclusive,
                           BillingGranularity granularity, BillingGrouping grouping) {
    public BillingQuery {
        if (startInclusive == null || endExclusive == null || !startInclusive.isBefore(endExclusive))
            throw new IllegalArgumentException("Billing query start must be before its exclusive end.");
    }
}
