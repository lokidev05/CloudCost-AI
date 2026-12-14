package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AiSubscriptionFeeObservationRepository extends JpaRepository<AiSubscriptionFeeObservation,UUID> {
    boolean existsByWorkspaceIdAndSourceIdAndSourceObservationId(String workspaceId,String sourceId,String id);

    @Query("""
        select new com.cloudcost.aiusage.AiSubscriptionFeeTotal(f.currency, sum(f.amount), count(f.id))
        from AiSubscriptionFeeObservation f
        where f.workspaceId = :workspaceId and f.observedAt >= :from and f.observedAt < :to
        group by f.currency order by f.currency
        """)
    List<AiSubscriptionFeeTotal> aggregateByCurrency(@Param("workspaceId") String workspaceId,
        @Param("from") Instant from, @Param("to") Instant to);

    List<AiSubscriptionFeeObservation> findAllByWorkspaceIdAndObservedAtGreaterThanEqualAndObservedAtLessThanOrderByObservedAtDesc(
        String workspaceId, Instant from, Instant to, Pageable pageable);
}
