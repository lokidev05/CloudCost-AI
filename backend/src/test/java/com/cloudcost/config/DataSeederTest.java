package com.cloudcost.config;

import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.repository.BudgetRepository;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class DataSeederTest {
    @Test
    void disabledSeederDoesNotReadOrWriteBillingOrBudgetRecords() {
        BillingRecordRepository records = mock(BillingRecordRepository.class);
        BudgetRepository budgets = mock(BudgetRepository.class);

        new DataSeeder(records, budgets, false).run();

        verifyNoInteractions(records, budgets);
    }
}
