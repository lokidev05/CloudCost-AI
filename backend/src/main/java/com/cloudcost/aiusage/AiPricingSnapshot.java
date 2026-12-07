package com.cloudcost.aiusage;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="ai_pricing_snapshots",uniqueConstraints={
    @UniqueConstraint(name="uk_ai_pricing_snapshot",columnNames={"workspace_id","provider_id","source_snapshot_id"}),
    @UniqueConstraint(name="uk_ai_pricing_source_snapshot",columnNames={"workspace_id","source_id","source_snapshot_id"})})
public class AiPricingSnapshot {
    @Id private UUID id;
    @Column(name="workspace_id",nullable=false,length=100) private String workspaceId;
    @Column(name="provider_id",nullable=false,length=64) private String providerId;
    @Column(name="source_id",nullable=false,length=80) private String sourceId;
    @Column(name="source_snapshot_id",nullable=false) private UUID sourceSnapshotId;
    @Column(name="model_id",nullable=false,length=160) private String modelId;
    @Column(name="token_category",nullable=false,length=64) private String tokenCategory;
    @Column(name="unit_price",nullable=false,precision=24,scale=10) private BigDecimal unitPrice;
    @Column(name="pricing_unit",nullable=false,length=32) private String pricingUnit;
    @Column(nullable=false,length=3) private String currency;
    @Column(name="effective_from",nullable=false) private Instant effectiveFrom;
    @Column(name="effective_to") private Instant effectiveTo;
    @Column(name="source_reference",nullable=false,length=200) private String sourceReference;
    @Column(name="observed_at",nullable=false) private Instant observedAt;
    protected AiPricingSnapshot() {}
    AiPricingSnapshot(String workspaceId,String providerId,String sourceId,UUID snapshotId,String modelId,String category,
            BigDecimal price,String pricingUnit,String currency,Instant effectiveFrom,Instant effectiveTo,
            String sourceReference,Instant observedAt) {
        this.id=UUID.randomUUID();this.workspaceId=workspaceId;this.providerId=providerId;this.sourceId=sourceId;
        this.sourceSnapshotId=snapshotId;this.modelId=modelId;this.tokenCategory=category;this.unitPrice=price;
        this.pricingUnit=pricingUnit;this.currency=currency;this.effectiveFrom=effectiveFrom;this.effectiveTo=effectiveTo;
        this.sourceReference=sourceReference;this.observedAt=observedAt;
    }
    public UUID getId(){return id;} public String getWorkspaceId(){return workspaceId;} public String getProviderId(){return providerId;}
    public String getSourceId(){return sourceId;} public UUID getSourceSnapshotId(){return sourceSnapshotId;}
    public String getModelId(){return modelId;} public String getTokenCategory(){return tokenCategory;}
    public BigDecimal getUnitPrice(){return unitPrice;} public String getPricingUnit(){return pricingUnit;}
    public String getCurrency(){return currency;} public Instant getEffectiveFrom(){return effectiveFrom;}
    public Instant getEffectiveTo(){return effectiveTo;} public String getSourceReference(){return sourceReference;}
    public Instant getObservedAt(){return observedAt;}
}
