package com.cloudcost.aiusage;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiPricingSnapshotRepository extends JpaRepository<AiPricingSnapshot,UUID> {
    boolean existsByWorkspaceIdAndProviderIdAndSourceSnapshotId(String workspaceId,String providerId,UUID snapshotId);
    Optional<AiPricingSnapshot> findByWorkspaceIdAndProviderIdAndSourceSnapshotId(String workspaceId,String providerId,UUID snapshotId);
    List<AiPricingSnapshot> findAllByWorkspaceIdOrderByProviderIdAscModelIdAscEffectiveFromDesc(String workspaceId);
}
