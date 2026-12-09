package com.cloudcost.aiusage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class AiUsageIngestionService {
    private final AiUsageEventRepository events;
    private final AiCostObservationRepository costs;
    private final AiPricingSnapshotRepository pricingSnapshots;
    private final AiAllowanceObservationRepository allowances;
    private final AiSubscriptionFeeObservationRepository subscriptionFees;
    private final AiSourceStatusRepository sources;
    private final Clock clock;
    private final String workspaceId;

    public AiUsageIngestionService(AiUsageEventRepository events,AiCostObservationRepository costs,
            AiPricingSnapshotRepository pricingSnapshots,
            AiAllowanceObservationRepository allowances,AiSubscriptionFeeObservationRepository subscriptionFees,
            AiSourceStatusRepository sources,Clock clock,
            @Value("${cloudcost.ai-usage.workspace-id:local}") String workspaceId) {
        this.events=events;this.costs=costs;this.pricingSnapshots=pricingSnapshots;this.allowances=allowances;this.subscriptionFees=subscriptionFees;
        this.sources=sources;this.clock=clock;
        if (workspaceId==null || !workspaceId.matches("[A-Za-z0-9._:-]{1,100}"))
            throw new IllegalStateException("AI_INGESTION_WORKSPACE_ID must be a 1-100 character identifier.");
        this.workspaceId=workspaceId;
    }

    @Transactional
    public AiBatchIngestionResult ingest(AiUsageBatchRequest batch) {
        Instant now=clock.instant(); int accepted=0,duplicates=0;
        Set<String> seen=new HashSet<>(); List<AiUsageEvent> pending=new ArrayList<>();
        for (AiUsageEventInput input:batch.events()) {
            String id=input.eventId().toLowerCase(Locale.ROOT);
            if (!seen.add(id) || events.existsByWorkspaceIdAndSourceIdAndSourceEventId(workspaceId,batch.sourceId(),id)) {
                duplicates++; continue;
            }
            pending.add(new AiUsageEvent(workspaceId,batch.providerId(),batch.sourceId(),id,input.modelId(),input.occurredAt(),now,
                input.inputTokens(),input.outputTokens(),input.cachedInputTokens(),input.cacheCreationTokens(),
                input.reasoningTokens(),input.durationMs(),input.outcome())); accepted++;
        }
        events.saveAll(pending);
        Instant lastEvent=pending.stream().map(AiUsageEvent::getOccurredAt).max(Instant::compareTo).orElse(null);
        updateStatus(batch.providerId(),batch.sourceId(),now,lastEvent);
        return new AiBatchIngestionResult(batch.providerId(),batch.sourceId(),batch.events().size(),accepted,duplicates);
    }

    @Transactional
    public AiBatchIngestionResult ingest(AiCostBatchRequest batch) {
        Instant now=clock.instant(); int accepted=0,duplicates=0; Set<String> seen=new HashSet<>();
        List<AiCostObservation> pending=new ArrayList<>();
        for (AiCostObservationInput input:batch.observations()) {
            String id=input.observationId().toLowerCase(Locale.ROOT);
            if (!seen.add(id) || costs.existsByWorkspaceIdAndSourceIdAndSourceObservationId(workspaceId,batch.sourceId(),id)) {
                duplicates++; continue;
            }
            // An authenticated source may report an estimate directly (for example, Claude
            // Code's documented cost_usd field). Such observations remain ESTIMATED and are
            // attributed to their sourceId; locally calculated estimates still require a snapshot.
            if (input.kind()==AiCostKind.ESTIMATED && input.pricingSnapshotId()==null &&
                !(batch.providerId().equals("anthropic") && batch.sourceId().equals("claude-code-otel") &&
                    input.currency().equalsIgnoreCase("USD")))
                throw new IllegalArgumentException("Estimated cost observations require a pricing snapshot or a supported source-reported estimate.");
            if (input.kind()==AiCostKind.PROVIDER_BILLED && input.pricingSnapshotId()!=null)
                throw new IllegalArgumentException("Provider-billed cost observations cannot reference an estimated pricing snapshot.");
            AiPricingSnapshot price=input.pricingSnapshotId()==null?null:pricingSnapshots
                .findByWorkspaceIdAndProviderIdAndSourceSnapshotId(workspaceId,batch.providerId(),input.pricingSnapshotId()).orElse(null);
            if(input.pricingSnapshotId()!=null && price==null)
                throw new IllegalArgumentException("The pricing snapshot does not exist in this workspace and provider.");
            if(price!=null && (input.observedAt().isBefore(price.getEffectiveFrom()) ||
                (price.getEffectiveTo()!=null && !input.observedAt().isBefore(price.getEffectiveTo()))))
                throw new IllegalArgumentException("The pricing snapshot is not effective at the observation time.");
            AiUsageEvent linkedEvent=input.usageEventId()==null?null:events
                .findByIdAndWorkspaceIdAndProviderId(input.usageEventId(),workspaceId,batch.providerId()).orElse(null);
            if(input.usageEventId()!=null && linkedEvent==null)
                throw new IllegalArgumentException("The linked usage event does not exist in this workspace and provider.");
            if(price!=null && !price.getCurrency().equalsIgnoreCase(input.currency()))
                throw new IllegalArgumentException("Estimated cost currency must match the referenced pricing snapshot.");
            if(price!=null && linkedEvent!=null && linkedEvent.getModelId()!=null &&
                !price.getModelId().equals(linkedEvent.getModelId()))
                throw new IllegalArgumentException("The pricing snapshot model must match the linked usage event.");
            pending.add(new AiCostObservation(workspaceId,batch.providerId(),batch.sourceId(),id,input.usageEventId(),
                input.kind(),input.amount(),input.currency().toUpperCase(Locale.ROOT),
                price==null?null:price.getId(),input.observedAt()));
            accepted++;
        }
        costs.saveAll(pending); updateStatus(batch.providerId(),batch.sourceId(),now,
            pending.stream().map(AiCostObservation::getObservedAt).max(Instant::compareTo).orElse(null));
        return new AiBatchIngestionResult(batch.providerId(),batch.sourceId(),batch.observations().size(),accepted,duplicates);
    }

    @Transactional
    public AiBatchIngestionResult ingest(AiAllowanceBatchRequest batch) {
        Instant now=clock.instant(); int accepted=0,duplicates=0; Set<String> seen=new HashSet<>();
        List<AiAllowanceObservation> pending=new ArrayList<>();
        for (AiAllowanceObservationInput input:batch.observations()) {
            String id=input.observationId().toLowerCase(Locale.ROOT);
            if (!seen.add(id) || allowances.existsByWorkspaceIdAndSourceIdAndSourceObservationId(workspaceId,batch.sourceId(),id)) {
                duplicates++; continue;
            }
            pending.add(new AiAllowanceObservation(workspaceId,batch.providerId(),batch.sourceId(),id,input.windowKind(),
                input.unit(),input.limitValue(),input.usedValue(),input.windowStartedAt(),input.resetsAt(),input.observedAt(),input.provenance()));
            accepted++;
        }
        allowances.saveAll(pending); updateStatus(batch.providerId(),batch.sourceId(),now,
            pending.stream().map(AiAllowanceObservation::getObservedAt).max(Instant::compareTo).orElse(null));
        return new AiBatchIngestionResult(batch.providerId(),batch.sourceId(),batch.observations().size(),accepted,duplicates);
    }

    @Transactional
    public AiBatchIngestionResult ingest(AiSubscriptionFeeBatchRequest batch) {
        Instant now=clock.instant(); int accepted=0,duplicates=0; Set<String> seen=new HashSet<>();
        List<AiSubscriptionFeeObservation> pending=new ArrayList<>();
        for (AiSubscriptionFeeObservationInput input:batch.observations()) {
            String id=input.observationId().toLowerCase(Locale.ROOT);
            if (!seen.add(id) || subscriptionFees.existsByWorkspaceIdAndSourceIdAndSourceObservationId(workspaceId,batch.sourceId(),id)) {
                duplicates++; continue;
            }
            if(input.periodStartedAt()!=null && input.periodEndsAt()!=null && !input.periodEndsAt().isAfter(input.periodStartedAt()))
                throw new IllegalArgumentException("Subscription billing period end must follow its start.");
            pending.add(new AiSubscriptionFeeObservation(workspaceId,batch.providerId(),batch.sourceId(),id,input.planId(),
                input.planName(),input.billingPeriod(),input.amount(),input.currency().toUpperCase(Locale.ROOT),
                input.periodStartedAt(),input.periodEndsAt(),input.observedAt(),input.provenance()));
            accepted++;
        }
        subscriptionFees.saveAll(pending); updateStatus(batch.providerId(),batch.sourceId(),now,
            pending.stream().map(AiSubscriptionFeeObservation::getObservedAt).max(Instant::compareTo).orElse(null));
        return new AiBatchIngestionResult(batch.providerId(),batch.sourceId(),batch.observations().size(),accepted,duplicates);
    }

    @Transactional
    public AiBatchIngestionResult ingest(AiPricingBatchRequest batch) {
        Instant now=clock.instant(); int accepted=0,duplicates=0; Set<UUID> seen=new HashSet<>();
        List<AiPricingSnapshot> pending=new ArrayList<>();
        for (AiPricingSnapshotInput input:batch.snapshots()) {
            if (!seen.add(input.snapshotId()) || pricingSnapshots.existsByWorkspaceIdAndProviderIdAndSourceSnapshotId(
                    workspaceId,batch.providerId(),input.snapshotId())) { duplicates++; continue; }
            pending.add(new AiPricingSnapshot(workspaceId,batch.providerId(),batch.sourceId(),input.snapshotId(),input.modelId(),
                input.tokenCategory(),input.unitPrice(),input.pricingUnit(),input.currency().toUpperCase(Locale.ROOT),
                input.effectiveFrom(),input.effectiveTo(),input.sourceReference(),input.observedAt())); accepted++;
        }
        pricingSnapshots.saveAll(pending); updateStatus(batch.providerId(),batch.sourceId(),now,
            pending.stream().map(AiPricingSnapshot::getObservedAt).max(Instant::compareTo).orElse(null));
        return new AiBatchIngestionResult(batch.providerId(),batch.sourceId(),batch.snapshots().size(),accepted,duplicates);
    }

    @Transactional(readOnly=true)
    public List<AiSourceStatusView> statuses() {
        Instant now=clock.instant();
        return sources.findAllByWorkspaceIdOrderByProviderIdAscSourceIdAsc(workspaceId).stream()
            .map(status->AiSourceStatusView.from(status,now)).toList();
    }

    @Transactional(readOnly=true)
    public List<AiPricingSnapshot> pricingSnapshots() { return pricingSnapshots.findAllByWorkspaceIdOrderByProviderIdAscModelIdAscEffectiveFromDesc(workspaceId); }

    private void updateStatus(String provider,String source,Instant now,Instant eventAt) {
        AiSourceStatus status=sources.findByWorkspaceIdAndProviderIdAndSourceId(workspaceId,provider,source)
            .orElseGet(()->new AiSourceStatus(workspaceId,provider,source,now,eventAt));
        status.received(now,eventAt); sources.save(status);
    }
}
