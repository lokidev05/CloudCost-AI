package com.cloudcost.service;

import com.cloudcost.model.BillingRecord;
import com.cloudcost.model.Budget;
import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.repository.BudgetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnalyticsServiceTest {
    private BillingRecordRepository billing;
    private BudgetRepository budgets;
    private AnalyticsService analytics;

    @BeforeEach
    void setUp() {
        billing = mock(BillingRecordRepository.class);
        budgets = mock(BudgetRepository.class);
        analytics = new AnalyticsService(billing, budgets,
            Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneId.of("UTC")));
        when(billing.findAll()).thenReturn(List.of(
            record("2026-10-10", "Amazon EC2", "10.00", "USD"),
            record("2026-11-03", "Amazon EC2", "50.00", "USD"),
            record("2026-12-03", "Amazon EC2", "100.00", "USD"),
            record("2026-12-03", "Amazon EC2", "900.00", "EUR")
        ));
        when(budgets.findAll()).thenReturn(List.of());
    }

    @Test
    void overviewUsesCalendarMonthAndOnlySelectedCurrency() {
        Map<String, Object> usd = analytics.overview("USD");
        assertEquals(new BigDecimal("100.00"), usd.get("currentMonthSpend"));
        assertEquals(new BigDecimal("50.00"), usd.get("previousMonthSpend"));
        assertEquals(new BigDecimal("100.00"), usd.get("percentageChange"));
        assertEquals(3, usd.get("recordCount"));
        assertEquals("USD", usd.get("currency"));

        Map<String, Object> eur = analytics.overview("EUR");
        assertEquals(new BigDecimal("900.00"), eur.get("currentMonthSpend"));
        assertEquals(1, eur.get("recordCount"));
    }

    @Test
    void monthlyFillsMissingMonthsAndForecastCountsThoseMonths() {
        when(billing.findAll()).thenReturn(List.of(
            record("2026-10-10", "Amazon EC2", "10.00", "USD"),
            record("2026-12-03", "Amazon EC2", "100.00", "USD")
        ));
        List<Map<String, Object>> monthly = analytics.monthly("USD");
        assertEquals(List.of("2026-10", "2026-11", "2026-12"),
            monthly.stream().map(row -> row.get("month")).toList());
        assertEquals(BigDecimal.ZERO, monthly.get(1).get("cost"));

        Map<String, Object> forecast = analytics.forecast("USD");
        assertEquals("2027-01", forecast.get("nextMonth"));
        assertEquals(new BigDecimal("145.00"), forecast.get("predictedSpend"));
        assertEquals("USD", forecast.get("currency"));
    }

    @Test
    void currenciesAreListedAndServicesRemainCurrencyScoped() {
        assertEquals(List.of("EUR", "USD"), analytics.currencies());
        assertEquals(new BigDecimal("160.00"), analytics.services("USD").get(0).get("cost"));
        assertEquals(new BigDecimal("900.00"), analytics.services("EUR").get(0).get("cost"));
        assertEquals(1, analytics.anomalies("USD").size());
        assertEquals(0, analytics.anomalies("EUR").size());
    }

    @Test
    void budgetInsightsCompareOnlyBudgetsInSelectedCurrency() {
        when(budgets.findAll()).thenReturn(List.of(
            new Budget("USD limit", new BigDecimal("80.00"), "USD"),
            new Budget("EUR limit", new BigDecimal("150.00"), "EUR")
        ));

        List<Map<String, Object>> insights = analytics.insights("USD");
        assertEquals(1, insights.stream().filter(item -> "Budget exceeded".equals(item.get("title"))).count());
        assertEquals(1, analytics.insights("EUR").stream()
            .filter(item -> "Budget exceeded".equals(item.get("title"))).count());
    }

    @Test
    void emptyDatabaseReturnsUsableEmptyAnalytics() {
        when(billing.findAll()).thenReturn(List.of());

        assertEquals(List.of(), analytics.currencies());
        assertEquals(0, analytics.monthly("USD").size());
        assertEquals(0, analytics.services("USD").size());
        assertEquals(0, analytics.anomalies("USD").size());
        assertEquals(BigDecimal.ZERO, analytics.overview("USD").get("currentMonthSpend"));
        assertEquals(0, analytics.overview("USD").get("recordCount"));
        assertEquals("Insufficient data", analytics.forecast("USD").get("method"));
        assertEquals(1, analytics.insights("USD").size());
    }

    private BillingRecord record(String date, String service, String cost, String currency) {
        return new BillingRecord(LocalDate.parse(date), "AWS", service, "us-east-1",
            BigDecimal.ONE, new BigDecimal(cost), currency);
    }
}
