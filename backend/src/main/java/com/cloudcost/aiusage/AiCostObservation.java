package com.cloudcost.aiusage;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="ai_cost_observations", uniqueConstraints=@UniqueConstraint(name="uk_ai_cost_observation_idempotency",
    columnNames={"workspace_id","source_id","source_observation_id"}))
public class AiCostObservation {
    @Id private UUID id;
    @Column(name="workspace_id",nullable=false,length=100) private String workspaceId;
    @Column(name="provider_id",nullable=false,length=64) private String providerId;
    @Column(name="source_id",nullable=false,length=80) private String sourceId;
    @Column(name="source_observation_id",nullable=false,length=160) private String sourceObservationId;
    @Column(name="usage_event_id") private UUID usageEventId;
    @Enumerated(EnumType.STRING) @Column(name="cost_kind",nullable=false,length=32) private AiCostKind costKind;
    @Column(nullable=false,precision=24,scale=10) private BigDecimal amount;
    @Column(nullable=false,length=3) private String currency;
    @Column(name="pricing_snapshot_id") private UUID pricingSnapshotId;
    @Column(name="observed_at",nullable=false) private Instant observedAt;
    protected AiCostObservation() {}
    AiCostObservation(String workspaceId,String providerId,String sourceId,String observationId,UUID usageEventId,
                      AiCostKind kind,BigDecimal amount,String currency,UUID pricingSnapshotId,Instant observedAt) {
        this.id=UUID.randomUUID();this.workspaceId=workspaceId;this.providerId=providerId;this.sourceId=sourceId;
        this.sourceObservationId=observationId;this.usageEventId=usageEventId;this.costKind=kind;this.amount=amount;
        this.currency=currency;this.pricingSnapshotId=pricingSnapshotId;this.observedAt=observedAt;
    }
    public UUID getId(){return id;} public String getWorkspaceId(){return workspaceId;} public String getProviderId(){return providerId;}
    public String getSourceId(){return sourceId;} public String getSourceObservationId(){return sourceObservationId;}
    public UUID getUsageEventId(){return usageEventId;} public AiCostKind getCostKind(){return costKind;}
    public BigDecimal getAmount(){return amount;} public String getCurrency(){return currency;}
    public UUID getPricingSnapshotId(){return pricingSnapshotId;} public Instant getObservedAt(){return observedAt;}
}
