package com.cloudcost.integration;

import com.cloudcost.config.DataSeeder;
import com.cloudcost.model.BillingRecord;
import com.cloudcost.model.Budget;
import com.cloudcost.dto.BudgetRequest;
import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.repository.BillingImportRepository;
import com.cloudcost.repository.BudgetRepository;
import com.cloudcost.service.BillingService;
import com.cloudcost.service.BudgetService;
import com.cloudcost.service.DuplicateImportException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {
        "spring.datasource.url=jdbc:h2:mem:cloudcost_phase3;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    })
class DatabasePersistenceIntegrationTest {

    @Autowired private BillingRecordRepository records;
    @Autowired private BillingImportRepository imports;
    @Autowired private BudgetRepository budgets;
    @Autowired private DataSeeder seeder;
    @Autowired private BillingService billingService;
    @Autowired private BudgetService budgetService;

    @BeforeEach
    void resetDisposableDatabase() {
        imports.deleteAll();
        records.deleteAll();
        budgets.deleteAll();
        seeder.run();
    }

    @Test
    void createsSchemaSeedsOnlyEmptyTablesAndPersistsRows() {
        assertEquals(12, records.count());
        assertEquals(1, budgets.count());

        seeder.run();
        assertEquals(12, records.count());
        assertEquals(1, budgets.count());

        BillingRecord inserted = records.saveAndFlush(new BillingRecord(LocalDate.parse("2025-01-04"),
            "AWS", "Amazon SQS", "us-east-1", new BigDecimal("2.5"), new BigDecimal("3.25"), "USD"));
        Budget budget = budgets.saveAndFlush(new Budget("Integration test", new BigDecimal("100.00"), "EUR"));

        assertNotNull(records.findById(inserted.getId()).orElse(null));
        assertNotNull(budgets.findById(budget.getId()).orElse(null));
        assertEquals(13, records.count());
        assertEquals(2, budgets.count());
    }

    @Test
    void importsTransactionallyAndSupportsPersistentBudgetCrud() throws Exception {
        long before = records.count();
        String csv = "date,provider,service,region,usage,cost,currency\n"
            + "2025-02-01,AWS,Amazon SQS,us-east-1,4,8.50,USD\n";
        MockMultipartFile file = new MockMultipartFile("file", "integration.csv", "text/csv",
            csv.getBytes(StandardCharsets.UTF_8));

        Map<String, Object> result = billingService.importCsv(file);
        assertEquals(1, result.get("imported"));
        assertEquals(before + 1, records.count());
        assertThrows(DuplicateImportException.class, () -> billingService.importCsv(file));

        BudgetRequest request = new BudgetRequest(" H2 integration ", new BigDecimal("75.00"), "eur");
        Budget created = budgetService.create(request);
        assertEquals("EUR", budgets.findById(created.getId()).orElseThrow().getCurrency());
        budgetService.update(created.getId(), new BudgetRequest("Updated", new BigDecimal("90.00"), "USD"));
        assertEquals("Updated", budgets.findById(created.getId()).orElseThrow().getName());
        budgetService.delete(created.getId());
        assertEquals(false, budgets.existsById(created.getId()));
    }
}
