package com.cloudcost.service;

import com.cloudcost.dto.BudgetRequest;
import com.cloudcost.model.Budget;
import com.cloudcost.repository.BudgetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BudgetServiceTest {
    private BudgetRepository repository;
    private BudgetService service;

    @BeforeEach
    void setUp() {
        repository = mock(BudgetRepository.class);
        service = new BudgetService(repository);
    }

    @Test
    void createsBudgetWithTrimmedNameAndUppercaseCurrency() {
        Budget budget = new Budget("Monthly", new BigDecimal("12.50"), "USD");
        when(repository.save(any(Budget.class))).thenReturn(budget);

        Budget created = service.create(new BudgetRequest(" Monthly ", new BigDecimal("12.50"), "usd"));

        assertEquals("Monthly", created.getName());
        assertEquals("USD", created.getCurrency());
        verify(repository).save(any(Budget.class));
    }

    @Test
    void updatesExistingBudgetAndReturnsMissingResourceForUnknownId() {
        Budget budget = new Budget("Old", new BigDecimal("10.00"), "USD");
        when(repository.findById(4L)).thenReturn(Optional.of(budget));
        when(repository.save(budget)).thenReturn(budget);

        Budget updated = service.update(4L, new BudgetRequest(" New ", new BigDecimal("45.00"), "eur"));

        assertEquals("New", updated.getName());
        assertEquals(new BigDecimal("45.00"), updated.getMonthlyLimit());
        assertEquals("EUR", updated.getCurrency());
        assertThrows(ResourceNotFoundException.class,
            () -> service.update(9L, new BudgetRequest("Missing", BigDecimal.ONE, "USD")));
    }

    @Test
    void deletesExistingBudgetAndRejectsUnknownId() {
        when(repository.existsById(2L)).thenReturn(true);
        service.delete(2L);
        verify(repository).deleteById(2L);
        when(repository.existsById(8L)).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> service.delete(8L));
        verify(repository, never()).deleteById(8L);
    }
}
