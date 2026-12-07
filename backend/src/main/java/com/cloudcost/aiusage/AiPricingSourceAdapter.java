package com.cloudcost.aiusage;

import java.time.Instant;
import java.util.List;

public interface AiPricingSourceAdapter {
    AiSourceDescriptor descriptor();
    List<AiPricingSnapshotInput> collectPricing(Instant effectiveAt);
}
