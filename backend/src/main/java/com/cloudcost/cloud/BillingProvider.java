package com.cloudcost.cloud;

import java.util.List;

/** Source of normalized cloud billing entries; analytics stay provider-agnostic. */
public interface BillingProvider {
    String id();
    String displayName();
    boolean simulated();
    List<CloudCostEntry> entries();
}
