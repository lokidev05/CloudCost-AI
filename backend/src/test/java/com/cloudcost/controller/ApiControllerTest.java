package com.cloudcost.controller;

import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.repository.BudgetRepository;
import com.cloudcost.service.AnalyticsService;
import com.cloudcost.service.BillingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ApiController.class)
class ApiControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private BillingRecordRepository billing;

    @MockBean
    private BudgetRepository budgets;

    @MockBean
    private BillingService billingService;

    @MockBean
    private AnalyticsService analytics;

    @Test
    void exposesCurrencyList() throws Exception {
        when(analytics.currencies()).thenReturn(List.of("EUR", "USD"));

        mockMvc.perform(get("/api/v1/analytics/currencies"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0]").value("EUR"))
            .andExpect(jsonPath("$[1]").value("USD"));
    }

    @Test
    void forwardsRequestedCurrencyToAnalytics() throws Exception {
        when(analytics.overview("EUR")).thenReturn(Map.of(
            "currentMonthSpend", new BigDecimal("12.50"), "previousMonthSpend", BigDecimal.ZERO,
            "percentageChange", BigDecimal.ZERO, "recordCount", 1, "currency", "EUR"));

        mockMvc.perform(get("/api/v1/dashboard/overview").param("currency", "EUR"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.currency").value("EUR"))
            .andExpect(jsonPath("$.currentMonthSpend").value(12.5));

        verify(analytics).overview("EUR");
    }

    @Test
    void keepsUsdAsTheDefaultCurrencyForExistingClients() throws Exception {
        when(analytics.monthly("USD")).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/analytics/monthly"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());

        verify(analytics).monthly("USD");
    }
}
