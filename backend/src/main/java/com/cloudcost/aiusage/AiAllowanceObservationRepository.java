package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface AiAllowanceObservationRepository extends JpaRepository<AiAllowanceObservation, UUID> {
    boolean existsByWorkspaceIdAndSourceIdAndSourceObservationId(String workspaceId, String sourceId, String id);
}
