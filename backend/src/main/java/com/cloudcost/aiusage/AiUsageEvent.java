package com.cloudcost.aiusage;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ai_usage_events", uniqueConstraints = @UniqueConstraint(name = "uk_ai_usage_event_idempotency",
    columnNames = {"workspace_id", "source_id", "source_event_id"}))
public class AiUsageEvent {
    @Id private UUID id;
    @Column(name="workspace_id", nullable=false, length=100) private String workspaceId;
    @Column(name="provider_id", nullable=false, length=64) private String providerId;
    @Column(name="source_id", nullable=false, length=80) private String sourceId;
    @Column(name="source_event_id", nullable=false, length=160) private String sourceEventId;
    @Column(name="model_id", length=160) private String modelId;
    @Column(name="occurred_at", nullable=false) private Instant occurredAt;
    @Column(name="received_at", nullable=false) private Instant receivedAt;
    @Column(name="input_tokens") private Long inputTokens;
    @Column(name="output_tokens") private Long outputTokens;
    @Column(name="cached_input_tokens") private Long cachedInputTokens;
    @Column(name="cache_creation_tokens") private Long cacheCreationTokens;
    @Column(name="reasoning_tokens") private Long reasoningTokens;
    @Column(name="duration_ms") private Long durationMs;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=32) private AiRequestOutcome outcome;

    protected AiUsageEvent() {}
    AiUsageEvent(String workspaceId, String providerId, String sourceId, String sourceEventId, String modelId,
                 Instant occurredAt, Instant receivedAt, Long inputTokens, Long outputTokens,
                 Long cachedInputTokens, Long cacheCreationTokens, Long reasoningTokens, Long durationMs,
                 AiRequestOutcome outcome) {
        this.id=UUID.randomUUID(); this.workspaceId=workspaceId; this.providerId=providerId; this.sourceId=sourceId;
        this.sourceEventId=sourceEventId; this.modelId=modelId; this.occurredAt=occurredAt; this.receivedAt=receivedAt;
        this.inputTokens=inputTokens; this.outputTokens=outputTokens; this.cachedInputTokens=cachedInputTokens;
        this.cacheCreationTokens=cacheCreationTokens; this.reasoningTokens=reasoningTokens;
        this.durationMs=durationMs; this.outcome=outcome;
    }
    public UUID getId(){return id;} public String getWorkspaceId(){return workspaceId;}
    public String getProviderId(){return providerId;} public String getSourceId(){return sourceId;}
    public String getSourceEventId(){return sourceEventId;} public String getModelId(){return modelId;}
    public Instant getOccurredAt(){return occurredAt;} public Instant getReceivedAt(){return receivedAt;}
    public Long getInputTokens(){return inputTokens;} public Long getOutputTokens(){return outputTokens;}
    public Long getCachedInputTokens(){return cachedInputTokens;} public Long getCacheCreationTokens(){return cacheCreationTokens;}
    public Long getReasoningTokens(){return reasoningTokens;} public Long getDurationMs(){return durationMs;}
    public AiRequestOutcome getOutcome(){return outcome;}
}
