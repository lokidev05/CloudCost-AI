package com.cloudcost.aiusage;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="ai_allowance_observations",uniqueConstraints=@UniqueConstraint(name="uk_ai_allowance_observation_idempotency",
    columnNames={"workspace_id","source_id","source_observation_id"}))
public class AiAllowanceObservation {
    @Id private UUID id;
    @Column(name="workspace_id",nullable=false,length=100) private String workspaceId;
    @Column(name="provider_id",nullable=false,length=64) private String providerId;
    @Column(name="source_id",nullable=false,length=80) private String sourceId;
    @Column(name="source_observation_id",nullable=false,length=160) private String sourceObservationId;
    @Column(name="window_kind",nullable=false,length=64) private String windowKind;
    @Column(nullable=false,length=32) private String unit;
    @Column(name="limit_value",precision=24,scale=6) private BigDecimal limitValue;
    @Column(name="used_value",precision=24,scale=6) private BigDecimal usedValue;
    @Column(name="window_started_at") private Instant windowStartedAt;
    @Column(name="resets_at") private Instant resetsAt;
    @Column(name="observed_at",nullable=false) private Instant observedAt;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=32) private AiObservationProvenance provenance;
    protected AiAllowanceObservation() {}
    AiAllowanceObservation(String workspaceId,String providerId,String sourceId,String observationId,String windowKind,
                           String unit,BigDecimal limitValue,BigDecimal usedValue,Instant windowStartedAt,
                           Instant resetsAt,Instant observedAt,AiObservationProvenance provenance) {
        this.id=UUID.randomUUID();this.workspaceId=workspaceId;this.providerId=providerId;this.sourceId=sourceId;
        this.sourceObservationId=observationId;this.windowKind=windowKind;this.unit=unit;this.limitValue=limitValue;
        this.usedValue=usedValue;this.windowStartedAt=windowStartedAt;this.resetsAt=resetsAt;
        this.observedAt=observedAt;this.provenance=provenance;
    }
    public UUID getId(){return id;} public String getWorkspaceId(){return workspaceId;} public String getProviderId(){return providerId;}
    public String getSourceId(){return sourceId;} public String getSourceObservationId(){return sourceObservationId;}
    public String getWindowKind(){return windowKind;} public String getUnit(){return unit;} public BigDecimal getLimitValue(){return limitValue;}
    public BigDecimal getUsedValue(){return usedValue;} public Instant getWindowStartedAt(){return windowStartedAt;}
    public Instant getResetsAt(){return resetsAt;} public Instant getObservedAt(){return observedAt;}
    public AiObservationProvenance getProvenance(){return provenance;}
}
