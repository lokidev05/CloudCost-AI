package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiSourceStatusRepository extends JpaRepository<AiSourceStatus, UUID> {
    Optional<AiSourceStatus> findByWorkspaceIdAndProviderIdAndSourceId(String workspaceId, String providerId, String sourceId);
    List<AiSourceStatus> findAllByWorkspaceIdOrderByProviderIdAscSourceIdAsc(String workspaceId);
}
