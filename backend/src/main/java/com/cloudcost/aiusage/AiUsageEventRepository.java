package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiUsageEventRepository extends JpaRepository<AiUsageEvent, UUID> {
    boolean existsByWorkspaceIdAndSourceIdAndSourceEventId(String workspaceId, String sourceId, String sourceEventId);
    boolean existsByIdAndWorkspaceId(UUID id, String workspaceId);
    boolean existsByIdAndWorkspaceIdAndProviderId(UUID id, String workspaceId, String providerId);
    Optional<AiUsageEvent> findByIdAndWorkspaceIdAndProviderId(UUID id,String workspaceId,String providerId);

    @Query("""
        select new com.cloudcost.aiusage.AiUsageGroup(e.providerId, count(e.id), sum(e.inputTokens),
            sum(e.outputTokens), sum(e.cachedInputTokens), sum(e.cacheCreationTokens), sum(e.reasoningTokens))
        from AiUsageEvent e
        where e.workspaceId = :workspaceId and e.occurredAt >= :from and e.occurredAt < :to
        group by e.providerId order by e.providerId
        """)
    List<AiUsageGroup> aggregateByProvider(@Param("workspaceId") String workspaceId,
        @Param("from") java.time.Instant from, @Param("to") java.time.Instant to);

    @Query("""
        select new com.cloudcost.aiusage.AiUsageGroup(e.modelId, count(e.id), sum(e.inputTokens),
            sum(e.outputTokens), sum(e.cachedInputTokens), sum(e.cacheCreationTokens), sum(e.reasoningTokens))
        from AiUsageEvent e
        where e.workspaceId = :workspaceId and e.occurredAt >= :from and e.occurredAt < :to
            and e.modelId is not null
        group by e.modelId order by count(e.id) desc, e.modelId asc
        """)
    List<AiUsageGroup> aggregateByModel(@Param("workspaceId") String workspaceId,
        @Param("from") java.time.Instant from, @Param("to") java.time.Instant to, Pageable pageable);

    @Query("select count(distinct e.modelId) from AiUsageEvent e where e.workspaceId = :workspaceId " +
        "and e.occurredAt >= :from and e.occurredAt < :to and e.modelId is not null")
    long countDistinctModels(@Param("workspaceId") String workspaceId,
        @Param("from") java.time.Instant from, @Param("to") java.time.Instant to);

    @Query(value = """
        select cast(date_trunc('day', occurred_at at time zone :timeZone) as date), count(*),
            coalesce(sum(input_tokens), 0), coalesce(sum(output_tokens), 0),
            coalesce(sum(cached_input_tokens), 0), coalesce(sum(cache_creation_tokens), 0),
            coalesce(sum(reasoning_tokens), 0)
        from ai_usage_events
        where workspace_id = :workspaceId and occurred_at >= :from and occurred_at < :to
        group by 1 order by 1
        """, nativeQuery = true)
    List<Object[]> aggregateDaily(@Param("workspaceId") String workspaceId, @Param("from") java.time.Instant from,
        @Param("to") java.time.Instant to, @Param("timeZone") String timeZone);

    @Query(value = """
        select cast(date_trunc('month', occurred_at at time zone :timeZone) as date), count(*),
            coalesce(sum(input_tokens), 0), coalesce(sum(output_tokens), 0),
            coalesce(sum(cached_input_tokens), 0), coalesce(sum(cache_creation_tokens), 0),
            coalesce(sum(reasoning_tokens), 0)
        from ai_usage_events
        where workspace_id = :workspaceId and occurred_at >= :from and occurred_at < :to
        group by 1 order by 1
        """, nativeQuery = true)
    List<Object[]> aggregateMonthly(@Param("workspaceId") String workspaceId, @Param("from") java.time.Instant from,
        @Param("to") java.time.Instant to, @Param("timeZone") String timeZone);

    @Query(value = """
        select e from AiUsageEvent e
        where e.workspaceId = :workspaceId and e.occurredAt >= :from and e.occurredAt < :to
            and (:providerId is null or e.providerId = :providerId)
            and (:modelId is null or e.modelId = :modelId)
            and (:sourceId is null or e.sourceId = :sourceId)
        """,
        countQuery = """
        select count(e) from AiUsageEvent e
        where e.workspaceId = :workspaceId and e.occurredAt >= :from and e.occurredAt < :to
            and (:providerId is null or e.providerId = :providerId)
            and (:modelId is null or e.modelId = :modelId)
            and (:sourceId is null or e.sourceId = :sourceId)
        """)
    Page<AiUsageEvent> searchAnalyticsEvents(@Param("workspaceId") String workspaceId,
        @Param("from") java.time.Instant from, @Param("to") java.time.Instant to,
        @Param("providerId") String providerId, @Param("modelId") String modelId,
        @Param("sourceId") String sourceId, Pageable pageable);
}
