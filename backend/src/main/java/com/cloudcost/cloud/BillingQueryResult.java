package com.cloudcost.cloud;

import java.util.List;

/** currency is taken from AWS MetricValue.Unit; it can be absent for an entirely empty AWS response. */
public record BillingQueryResult(List<CloudCostEntry> entries, String currency) {
    public BillingQueryResult { entries = List.copyOf(entries); }
}
