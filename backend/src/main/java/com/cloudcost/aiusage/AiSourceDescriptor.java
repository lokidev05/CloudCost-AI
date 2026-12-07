package com.cloudcost.aiusage;

import java.util.Set;

public record AiSourceDescriptor(String providerId, String sourceId, Set<AiSourceCapability> capabilities) {
    public AiSourceDescriptor { capabilities = Set.copyOf(capabilities); }
}
