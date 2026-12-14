package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AiCostObservationRepository extends JpaRepository<AiCostObservation, UUID> {
    boolean existsByWorkspaceIdAndSourceIdAndSourceObservationId(String workspaceId, String sourceId, String id);

    @Query("""
        select new com.cloudcost.aiusage.AiCostBreakdown(c.providerId, coalesce(e.modelId, p.modelId),
            c.currency, c.costKind, sum(c.amount), count(c.id))
        from AiCostObservation c
        left join AiUsageEvent e on e.workspaceId = :workspaceId and
            (e.id = c.usageEventId or (e.providerId = c.providerId and e.sourceId = c.sourceId
                and e.sourceEventId = c.sourceObservationId))
        left join AiPricingSnapshot p on p.workspaceId = :workspaceId and p.id = c.pricingSnapshotId
        where c.workspaceId = :workspaceId and c.observedAt >= :from and c.observedAt < :to
        group by c.providerId, coalesce(e.modelId, p.modelId), c.currency, c.costKind
        order by c.providerId, c.currency, c.costKind
        """)
    List<AiCostBreakdown> aggregate(@Param("workspaceId") String workspaceId,
        @Param("from") Instant from, @Param("to") Instant to);

    List<AiCostObservation> findAllByWorkspaceIdAndUsageEventIdIn(String workspaceId, Collection<UUID> eventIds);

    List<AiCostObservation> findAllByWorkspaceIdAndSourceObservationIdIn(String workspaceId,
        Collection<String> observationIds);
}
