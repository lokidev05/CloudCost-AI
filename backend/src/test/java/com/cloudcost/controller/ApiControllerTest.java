package com.cloudcost.controller;

import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.model.Budget;
import com.cloudcost.model.BillingRecord;
import com.cloudcost.service.AnalyticsService;
import com.cloudcost.cloud.BillingProviderService;
import com.cloudcost.cloud.BillingProviderException;
import com.cloudcost.cloud.UnsupportedBillingCurrencyException;
import com.cloudcost.service.BillingService;
import com.cloudcost.service.BudgetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockMultipartFile;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ApiController.class)
class ApiControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private BillingRecordRepository billing;

    @MockBean
    private BudgetService budgets;

    @MockBean
    private BillingService billingService;

    @MockBean
    private AnalyticsService analytics;

    @MockBean
    private BillingProviderService cloudCosts;

    @MockBean
    private DataSource dataSource;

    @Test
    void exposesCurrencyList() throws Exception {
        when(analytics.currencies()).thenReturn(List.of("EUR", "USD"));

        mockMvc.perform(get("/api/v1/analytics/currencies"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0]").value("EUR"))
            .andExpect(jsonPath("$[1]").value("USD"));
    }

    @Test
    void exposesClearlySimulatedCloudProviderAndCosts() throws Exception {
        when(cloudCosts.providers()).thenReturn(Map.of("activeProvider", "demo", "simulated", true));
        when(cloudCosts.overview("USD", null, null)).thenReturn(Map.of("provider", "demo", "simulated", true,
            "currency", "USD", "data", Map.of("totalSpend", new BigDecimal("10.00"))));
        mockMvc.perform(get("/api/v1/cloud/providers")).andExpect(status().isOk()).andExpect(jsonPath("$.simulated").value(true));
        mockMvc.perform(get("/api/v1/cloud/costs/overview")).andExpect(status().isOk())
            .andExpect(jsonPath("$.provider").value("demo")).andExpect(jsonPath("$.data.totalSpend").value(10));
        verify(cloudCosts).overview("USD", null, null);
    }

    @Test
    void cloudErrorsHaveSafeStructuredStatuses() throws Exception {
        when(cloudCosts.monthly("USD", null, null)).thenThrow(new BillingProviderException(
            "AWS_AUTHENTICATION_REQUIRED", "Configure AWS credentials.", org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
        mockMvc.perform(get("/api/v1/cloud/costs/monthly"))
            .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AWS_AUTHENTICATION_REQUIRED"))
            .andExpect(jsonPath("$.error").value("Configure AWS credentials."));

        when(cloudCosts.monthly("EUR", null, null)).thenThrow(new UnsupportedBillingCurrencyException("EUR", "USD"));
        mockMvc.perform(get("/api/v1/cloud/costs/monthly").param("currency", "EUR"))
            .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("UNSUPPORTED_CURRENCY"))
            .andExpect(jsonPath("$.actualCurrency").value("USD"));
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

    @Test
    void healthReportsDatabaseAvailability() throws Exception {
        Connection connection = org.mockito.Mockito.mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);

        mockMvc.perform(get("/api/v1/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.database").value("UP"));
    }

    @Test
    void healthReturnsUnavailableWhenDatabaseCannotBeReached() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("private connection detail"));

        mockMvc.perform(get("/api/v1/health"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.database").value("DOWN"));
    }

    @Test
    void createsUpdatesAndDeletesBudgetsThroughTheApi() throws Exception {
        Budget budget = new Budget("Monthly", new BigDecimal("50.00"), "USD");
        when(budgets.create(any())).thenReturn(budget);
        when(budgets.update(org.mockito.ArgumentMatchers.eq(7L), any())).thenReturn(budget);

        mockMvc.perform(post("/api/v1/budgets").contentType("application/json")
                .content("{\"name\":\"Monthly\",\"monthlyLimit\":50,\"currency\":\"usd\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Monthly"));
        mockMvc.perform(put("/api/v1/budgets/7").contentType("application/json")
                .content("{\"name\":\"Monthly\",\"monthlyLimit\":50,\"currency\":\"USD\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/budgets/7"))
            .andExpect(status().isNoContent());
        verify(budgets).delete(7L);
    }

    @Test
    void rejectsInvalidBudgetRequestsWithBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/budgets").contentType("application/json")
                .content("{\"name\":\" \",\"monthlyLimit\":0,\"currency\":\"USDX\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Request validation failed."))
            .andExpect(jsonPath("$.details").isArray());
        verifyNoInteractions(budgets);
    }

    @Test
    void exposesServiceAnomalyForecastInsightBudgetAndRecordEndpoints() throws Exception {
        when(analytics.services("USD")).thenReturn(List.of(Map.of("service", "EC2", "cost", BigDecimal.TEN)));
        when(analytics.anomalies("USD")).thenReturn(List.of());
        when(analytics.forecast("USD")).thenReturn(Map.of("nextMonth", "2027-01", "predictedSpend", BigDecimal.TEN));
        when(analytics.insights("USD")).thenReturn(List.of(Map.of("title", "Largest cost area")));
        when(budgets.findAll()).thenReturn(List.of(new Budget("Monthly", BigDecimal.TEN, "USD")));
        when(billing.findAllByOrderByDateDesc()).thenReturn(List.of(new BillingRecord(LocalDate.parse("2026-12-01"),
            "AWS", "EC2", "west", BigDecimal.ONE, BigDecimal.TEN, "USD")));

        mockMvc.perform(get("/api/v1/analytics/services")).andExpect(status().isOk()).andExpect(jsonPath("$[0].service").value("EC2"));
        mockMvc.perform(get("/api/v1/analytics/anomalies")).andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        mockMvc.perform(get("/api/v1/analytics/forecast")).andExpect(status().isOk()).andExpect(jsonPath("$.nextMonth").value("2027-01"));
        mockMvc.perform(get("/api/v1/insights")).andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("Largest cost area"));
        mockMvc.perform(get("/api/v1/budgets")).andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Monthly"));
        mockMvc.perform(get("/api/v1/billing/records")).andExpect(status().isOk()).andExpect(jsonPath("$[0].service").value("EC2"));
    }

    @Test
    void validatesCurrencyAndReturnsTheCsvImportSummary() throws Exception {
        when(billingService.importCsv(any())).thenReturn(Map.of("imported", 2, "rejected", 1,
            "errors", List.of("Row 3: cost must be non-negative."), "message", "Partial import."));

        mockMvc.perform(get("/api/v1/analytics/monthly").param("currency", "USDollars"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Request validation failed."));
        mockMvc.perform(multipart("/api/v1/billing/import").file(new MockMultipartFile(
                "file", "billing.csv", "text/csv", "date,provider".getBytes())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.imported").value(2))
            .andExpect(jsonPath("$.rejected").value(1));
    }

    @Test
    void handlesMissingPartsAndUnknownBudgetIdsWithClientStatusCodes() throws Exception {
        mockMvc.perform(multipart("/api/v1/billing/import"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").exists());
        when(budgets.update(org.mockito.ArgumentMatchers.eq(999L), any()))
            .thenThrow(new com.cloudcost.service.ResourceNotFoundException("Budget", 999L));
        mockMvc.perform(put("/api/v1/budgets/999").contentType("application/json")
                .content("{\"name\":\"Missing\",\"monthlyLimit\":10,\"currency\":\"USD\"}"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error").value("Budget 999 was not found."));
    }

    @Test
    void duplicateCsvUploadReturnsConflictWithAnImportSummary() throws Exception {
        when(billingService.importCsv(any())).thenThrow(new com.cloudcost.service.DuplicateImportException(3));

        mockMvc.perform(multipart("/api/v1/billing/import").file(new MockMultipartFile(
                "file", "already-imported.csv", "text/csv", "date,provider".getBytes())))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.imported").value(0))
            .andExpect(jsonPath("$.rejected").value(3))
            .andExpect(jsonPath("$.error").value("This CSV file has already been imported."));
    }
}
