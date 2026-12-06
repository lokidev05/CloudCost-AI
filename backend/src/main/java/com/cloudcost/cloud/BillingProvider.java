package com.cloudcost.cloud;

/** Source of normalized billing entries; analytics stay provider-agnostic. */
public interface BillingProvider {
    String id();
    String displayName();
    boolean simulated();
    BillingQueryResult query(BillingQuery query);
    ProviderStatus status();
    default String reportedCurrency() { return null; }
}
