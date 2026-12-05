package com.cloudcost.repository;

import com.cloudcost.model.BillingRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface BillingRecordRepository extends JpaRepository<BillingRecord, Long> {
    List<BillingRecord> findAllByOrderByDateDesc();
    List<BillingRecord> findByDateBetweenOrderByDateAsc(LocalDate start, LocalDate end);
}
