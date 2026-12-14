package com.cloudcost.config;

import com.cloudcost.model.BillingRecord;
import com.cloudcost.model.Budget;
import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.repository.BudgetRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Component
public class DataSeeder implements CommandLineRunner {
    private final BillingRecordRepository records;
    private final BudgetRepository budgets;
    private final boolean seedDemoData;

    public DataSeeder(BillingRecordRepository records, BudgetRepository budgets,
                      @Value("${cloudcost.demo-data.seed-on-empty:true}") boolean seedDemoData) {
        this.records = records;
        this.budgets = budgets;
        this.seedDemoData = seedDemoData;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!seedDemoData) return;
        if (records.count() == 0) records.saveAll(seedRecords());
        if (budgets.count() == 0) {
            budgets.save(new Budget("Monthly cloud budget", new BigDecimal("500.00"), "USD"));
        }
    }

    private List<BillingRecord> seedRecords() {
        String[][] rows = {
            {"2026-09-03", "AWS", "Amazon EC2", "ap-south-1", "100", "120.00"},
            {"2026-09-12", "AWS", "Amazon S3", "ap-south-1", "800", "28.00"},
            {"2026-09-18", "AWS", "Amazon RDS", "ap-south-1", "30", "65.00"},
            {"2026-10-04", "AWS", "Amazon EC2", "ap-south-1", "130", "145.00"},
            {"2026-10-13", "AWS", "Amazon S3", "ap-south-1", "950", "32.00"},
            {"2026-10-21", "AWS", "Amazon RDS", "ap-south-1", "30", "70.00"},
            {"2026-11-02", "AWS", "Amazon EC2", "ap-south-1", "180", "220.00"},
            {"2026-11-10", "AWS", "Amazon S3", "ap-south-1", "1200", "45.00"},
            {"2026-11-19", "AWS", "Amazon RDS", "ap-south-1", "40", "95.00"},
            {"2026-12-02", "AWS", "Amazon EC2", "ap-south-1", "210", "280.00"},
            {"2026-12-02", "AWS", "Amazon S3", "ap-south-1", "1300", "52.00"},
            {"2026-12-03", "AWS", "Amazon RDS", "ap-south-1", "42", "110.00"}
        };
        List<BillingRecord> seeded = new ArrayList<>();
        for (String[] row : rows) {
            seeded.add(new BillingRecord(LocalDate.parse(row[0]), row[1], row[2], row[3],
                new BigDecimal(row[4]), new BigDecimal(row[5]), "USD"));
        }
        return seeded;
    }
}
