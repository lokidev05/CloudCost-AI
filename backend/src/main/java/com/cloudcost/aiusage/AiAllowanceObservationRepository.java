package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AiAllowanceObservationRepository extends JpaRepository<AiAllowanceObservation, UUID> {
    boolean existsByWorkspaceIdAndSourceIdAndSourceObservationId(String workspaceId, String sourceId, String id);

    List<AiAllowanceObservation> findAllByWorkspaceIdAndObservedAtGreaterThanEqualAndObservedAtLessThanOrderByObservedAtDesc(
        String workspaceId, Instant from, Instant to, Pageable pageable);
}
