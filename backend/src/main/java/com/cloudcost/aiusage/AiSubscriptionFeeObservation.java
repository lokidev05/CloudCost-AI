package com.cloudcost.aiusage;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="ai_subscription_fee_observations",uniqueConstraints=@UniqueConstraint(name="uk_ai_subscription_fee_idempotency",
    columnNames={"workspace_id","source_id","source_observation_id"}))
public class AiSubscriptionFeeObservation {
    @Id private UUID id;
    @Column(name="workspace_id",nullable=false,length=100) private String workspaceId;
    @Column(name="provider_id",nullable=false,length=64) private String providerId;
    @Column(name="source_id",nullable=false,length=80) private String sourceId;
    @Column(name="source_observation_id",nullable=false,length=160) private String sourceObservationId;
    @Column(name="plan_id",nullable=false,length=120) private String planId;
    @Column(name="plan_name",nullable=false,length=160) private String planName;
    @Column(name="billing_period",nullable=false,length=32) private String billingPeriod;
    @Column(nullable=false,precision=24,scale=10) private BigDecimal amount;
    @Column(nullable=false,length=3) private String currency;
    @Column(name="period_started_at") private Instant periodStartedAt;
    @Column(name="period_ends_at") private Instant periodEndsAt;
    @Column(name="observed_at",nullable=false) private Instant observedAt;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=32) private AiObservationProvenance provenance;
    protected AiSubscriptionFeeObservation() {}
    AiSubscriptionFeeObservation(String workspaceId,String providerId,String sourceId,String observationId,String planId,
            String planName,String billingPeriod,BigDecimal amount,String currency,Instant periodStartedAt,
            Instant periodEndsAt,Instant observedAt,AiObservationProvenance provenance) {
        this.id=UUID.randomUUID();this.workspaceId=workspaceId;this.providerId=providerId;this.sourceId=sourceId;
        this.sourceObservationId=observationId;this.planId=planId;this.planName=planName;this.billingPeriod=billingPeriod;
        this.amount=amount;this.currency=currency;this.periodStartedAt=periodStartedAt;this.periodEndsAt=periodEndsAt;
        this.observedAt=observedAt;this.provenance=provenance;
    }
    public UUID getId(){return id;} public String getWorkspaceId(){return workspaceId;} public String getProviderId(){return providerId;}
    public String getSourceId(){return sourceId;} public String getSourceObservationId(){return sourceObservationId;}
    public String getPlanId(){return planId;} public String getPlanName(){return planName;} public String getBillingPeriod(){return billingPeriod;}
    public BigDecimal getAmount(){return amount;} public String getCurrency(){return currency;}
    public Instant getPeriodStartedAt(){return periodStartedAt;} public Instant getPeriodEndsAt(){return periodEndsAt;}
    public Instant getObservedAt(){return observedAt;} public AiObservationProvenance getProvenance(){return provenance;}
}
