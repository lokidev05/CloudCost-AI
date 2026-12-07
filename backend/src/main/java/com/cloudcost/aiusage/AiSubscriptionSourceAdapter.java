package com.cloudcost.aiusage;

import java.time.Instant;
import java.util.List;

public interface AiSubscriptionSourceAdapter {
    AiSourceDescriptor descriptor();
    List<AiSubscriptionFeeObservationInput> collectSubscriptionFees(Instant since);
    List<AiAllowanceObservationInput> collectAllowance(Instant observedAt);
}
