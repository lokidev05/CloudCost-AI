package com.cloudcost.aiusage;

import java.time.Instant;
import java.util.List;

public interface AiBillingSourceAdapter {
    AiSourceDescriptor descriptor();
    List<AiCostObservationInput> collectCosts(Instant from, Instant to);
}
