package com.cloudcost.aiusage;

import java.time.Instant;
import java.util.List;

public interface AiTelemetrySourceAdapter {
    AiSourceDescriptor descriptor();
    List<AiUsageEventInput> collectUsage(Instant since);
}
