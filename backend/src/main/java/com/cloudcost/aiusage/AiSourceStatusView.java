package com.cloudcost.aiusage;

import java.time.Instant;

public record AiSourceStatusView(String providerId,String sourceId,String connectionStatus,
                                 Instant lastSuccessfulBatchAt,Instant lastEventAt,long secondsSinceLastBatch) {
    static AiSourceStatusView from(AiSourceStatus status,Instant now) {
        return new AiSourceStatusView(status.getProviderId(),status.getSourceId(),status.getConnectionStatus(),
            status.getLastSuccessfulBatchAt(),status.getLastEventAt(),
            Math.max(0,now.getEpochSecond()-status.getLastSuccessfulBatchAt().getEpochSecond()));
    }
}
