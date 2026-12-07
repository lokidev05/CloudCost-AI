package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface AiSubscriptionFeeObservationRepository extends JpaRepository<AiSubscriptionFeeObservation,UUID> {
    boolean existsByWorkspaceIdAndSourceIdAndSourceObservationId(String workspaceId,String sourceId,String id);
}
