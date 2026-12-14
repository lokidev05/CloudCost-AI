package com.cloudcost.aiusage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToLongFunction;

@Service
public class AiAnalyticsService {
    private static final int MAX_EVENT_PAGE_SIZE = 100;
    private static final int OBSERVATION_PAGE_SIZE = 100;
    private static final int MAX_MODEL_GROUPS = 100;

    private final AiUsageEventRepository events;
    private final AiCostObservationRepository costs;
    private final AiSubscriptionFeeObservationRepository fees;
    private final AiAllowanceObservationRepository allowances;
    private final AiSourceStatusRepository sources;
    private final Clock clock;
    private final String workspaceId;

    public AiAnalyticsService(AiUsageEventRepository events, AiCostObservationRepository costs,
            AiSubscriptionFeeObservationRepository fees, AiAllowanceObservationRepository allowances,
            AiSourceStatusRepository sources, Clock clock,
            @Value("${cloudcost.ai-usage.workspace-id:local}") String workspaceId) {
        this.events = events;
        this.costs = costs;
        this.fees = fees;
        this.allowances = allowances;
        this.sources = sources;
        this.clock = clock;
        this.workspaceId = workspaceId;
    }

    @Transactional(readOnly = true)
    public AiAnalyticsReport report(LocalDate from, LocalDate to, String timeZone) {
        AiAnalyticsRange range = range(from, to, timeZone);
        List<AiUsageGroup> providers = events.aggregateByProvider(workspaceId,
            range.startInclusive(), range.endExclusive());
        List<AiUsageGroup> models = events.aggregateByModel(workspaceId,
            range.startInclusive(), range.endExclusive(), PageRequest.of(0, MAX_MODEL_GROUPS));
        long requestCount = sum(providers, AiUsageGroup::requestCount);
        long input = sum(providers, AiUsageGroup::inputTokens);
        long output = sum(providers, AiUsageGroup::outputTokens);
        long cached = sum(providers, AiUsageGroup::cachedInputTokens);
        long cacheCreation = sum(providers, AiUsageGroup::cacheCreationTokens);
        long reasoning = sum(providers, AiUsageGroup::reasoningTokens);
        AiUsageSummary summary = new AiUsageSummary(requestCount, providers.size(),
            events.countDistinctModels(workspaceId, range.startInclusive(), range.endExclusive()),
            input + output, input, output, cached, cacheCreation, reasoning);

        List<AiUsageTrendPoint> daily = trend(events.aggregateDaily(workspaceId,
            range.startInclusive(), range.endExclusive(), range.zone().getId()));
        List<AiUsageTrendPoint> monthly = trend(events.aggregateMonthly(workspaceId,
            range.startInclusive(), range.endExclusive(), range.zone().getId()));
        List<AiCostBreakdown> costBreakdown = costs.aggregate(workspaceId,
            range.startInclusive(), range.endExclusive());
        List<AiSubscriptionFeeTotal> feeTotals = fees.aggregateByCurrency(workspaceId,
            range.startInclusive(), range.endExclusive());
        List<AiSubscriptionFeeView> recentFees = fees
            .findAllByWorkspaceIdAndObservedAtGreaterThanEqualAndObservedAtLessThanOrderByObservedAtDesc(
                workspaceId, range.startInclusive(), range.endExclusive(), PageRequest.of(0, OBSERVATION_PAGE_SIZE))
            .stream().map(AiSubscriptionFeeView::from).toList();
        List<AiAllowanceView> recentAllowances = allowances
            .findAllByWorkspaceIdAndObservedAtGreaterThanEqualAndObservedAtLessThanOrderByObservedAtDesc(
                workspaceId, range.startInclusive(), range.endExclusive(), PageRequest.of(0, OBSERVATION_PAGE_SIZE))
            .stream().map(AiAllowanceView::from).toList();
        List<AiSourceStatusView> sourceViews = sources.findAllByWorkspaceIdOrderByProviderIdAscSourceIdAsc(workspaceId)
            .stream().map(source -> AiSourceStatusView.from(source, clock.instant())).toList();

        return new AiAnalyticsReport(range.from(), range.to(), range.zone().getId(), summary, providers, models,
            daily, monthly, costBreakdown, feeTotals, recentFees, recentAllowances, sourceViews);
    }

    @Transactional(readOnly = true)
    public Page<AiUsageEventView> events(LocalDate from, LocalDate to, String timeZone,
            String providerId, String modelId, String sourceId, Pageable pageable) {
        AiAnalyticsRange range = range(from, to, timeZone);
        if (pageable.getPageSize() < 1 || pageable.getPageSize() > MAX_EVENT_PAGE_SIZE) {
            throw new IllegalArgumentException("Event page size must be between 1 and " + MAX_EVENT_PAGE_SIZE + ".");
        }
        Pageable safePage = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
            Sort.by(Sort.Direction.DESC, "occurredAt"));
        String provider = filter(providerId, 64, "providerId");
        String model = filter(modelId, 160, "modelId");
        String source = filter(sourceId, 80, "sourceId");
        Page<AiUsageEvent> page = events.searchAnalyticsEvents(workspaceId, range.startInclusive(),
            range.endExclusive(), provider, model, source, safePage);
        if (page.isEmpty()) {
            return new PageImpl<>(List.of(), safePage, page.getTotalElements());
        }

        Set<UUID> eventIds = new HashSet<>();
        Set<String> sourceIds = new HashSet<>();
        for (AiUsageEvent event : page.getContent()) {
            eventIds.add(event.getId());
            sourceIds.add(event.getSourceEventId());
        }
        Map<UUID, AiCostObservation> observations = new HashMap<>();
        costs.findAllByWorkspaceIdAndUsageEventIdIn(workspaceId, eventIds)
            .forEach(cost -> observations.put(cost.getId(), cost));
        costs.findAllByWorkspaceIdAndSourceObservationIdIn(workspaceId, sourceIds)
            .forEach(cost -> observations.put(cost.getId(), cost));

        Map<UUID, List<AiEventCostView>> byEvent = new HashMap<>();
        for (AiCostObservation cost : observations.values()) {
            for (AiUsageEvent event : page.getContent()) {
                boolean linkedById = event.getId().equals(cost.getUsageEventId());
                boolean linkedBySourceIdentity = event.getProviderId().equals(cost.getProviderId()) &&
                    event.getSourceId().equals(cost.getSourceId()) &&
                    event.getSourceEventId().equals(cost.getSourceObservationId());
                if (linkedById || linkedBySourceIdentity) {
                    byEvent.computeIfAbsent(event.getId(), ignored -> new ArrayList<>())
                        .add(AiEventCostView.from(cost));
                }
            }
        }
        List<AiUsageEventView> content = page.getContent().stream()
            .map(event -> AiUsageEventView.from(event, byEvent.getOrDefault(event.getId(), List.of()).stream()
                .sorted(Comparator.comparing(AiEventCostView::observedAt)).toList()))
            .toList();
        return new PageImpl<>(content, safePage, page.getTotalElements());
    }

    private AiAnalyticsRange range(LocalDate from, LocalDate to, String timeZone) {
        return AiAnalyticsRange.create(from, to, timeZone, clock);
    }

    private static List<AiUsageTrendPoint> trend(List<Object[]> rows) {
        return rows.stream().map(row -> new AiUsageTrendPoint(date(row[0]), number(row[1]), number(row[2]),
            number(row[3]), number(row[4]), number(row[5]), number(row[6]))).toList();
    }

    private static LocalDate date(Object value) {
        if (value instanceof LocalDate localDate) return localDate;
        if (value instanceof Date date) return date.toLocalDate();
        if (value instanceof Timestamp timestamp) return timestamp.toLocalDateTime().toLocalDate();
        throw new IllegalStateException("Analytics query returned an unsupported date value.");
    }

    private static long number(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    private static long sum(List<AiUsageGroup> values, ToLongFunction<AiUsageGroup> field) {
        return values.stream().mapToLong(field).sum();
    }

    private static String filter(String value, int max, String name) {
        if (value == null || value.isBlank()) return null;
        String result = value.trim();
        if (result.length() > max) throw new IllegalArgumentException(name + " is too long.");
        return result;
    }
}
