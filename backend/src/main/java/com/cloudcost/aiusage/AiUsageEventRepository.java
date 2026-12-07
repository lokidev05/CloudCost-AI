package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiUsageEventRepository extends JpaRepository<AiUsageEvent, UUID> {
    boolean existsByWorkspaceIdAndSourceIdAndSourceEventId(String workspaceId, String sourceId, String sourceEventId);
    boolean existsByIdAndWorkspaceId(UUID id, String workspaceId);
    boolean existsByIdAndWorkspaceIdAndProviderId(UUID id, String workspaceId, String providerId);
    Optional<AiUsageEvent> findByIdAndWorkspaceIdAndProviderId(UUID id,String workspaceId,String providerId);
}
