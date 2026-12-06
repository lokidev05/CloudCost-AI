package com.cloudcost.repository;

import com.cloudcost.model.BillingImport;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface BillingImportRepository extends JpaRepository<BillingImport, Long> {
    Optional<BillingImport> findBySha256(String sha256);
}
