package com.cloudcost.controller;

import com.cloudcost.dto.BudgetRequest;
import com.cloudcost.model.*;
import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.service.*;
import com.cloudcost.cloud.BillingProviderService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.sql.SQLException;
import java.util.*;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import javax.sql.DataSource;

@RestController
@RequestMapping("/api/v1")
@Validated
public class ApiController {
    private final BillingRecordRepository billing;
    private final BudgetService budgets;
    private final BillingService billingService;
    private final AnalyticsService analytics;
    private final DataSource dataSource;
    private final BillingProviderService cloudCosts;
    public ApiController(BillingRecordRepository billing, BudgetService budgets,
                         BillingService billingService, AnalyticsService analytics, DataSource dataSource, BillingProviderService cloudCosts) {
        this.billing=billing; this.budgets=budgets; this.billingService=billingService;
        this.analytics=analytics; this.dataSource=dataSource;
        this.cloudCosts=cloudCosts;
    }
    @GetMapping("/health") public ResponseEntity<Map<String,String>> health() {
        try (var connection = dataSource.getConnection()) {
            if (!connection.isValid(2)) throw new SQLException("Database connection is not valid");
            return ResponseEntity.ok(Map.of("status", "UP", "application", "CloudCost AI", "database", "UP"));
        } catch (SQLException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("status", "DOWN", "application", "CloudCost AI", "database", "DOWN"));
        }
    }
    @GetMapping("/analytics/currencies") public List<String> currencies(){return analytics.currencies();}
    @GetMapping("/cloud/providers") public Map<String,Object> cloudProviders(){return cloudCosts.providers();}
    @GetMapping("/cloud/costs/overview") public Map<String,Object> cloudOverview(@RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return cloudCosts.overview(currency,from,to);}
    @GetMapping("/cloud/costs/monthly") public Map<String,Object> cloudMonthly(@RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return cloudCosts.monthly(currency,from,to);}
    @GetMapping("/cloud/costs/services") public Map<String,Object> cloudServices(@RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return cloudCosts.services(currency,from,to);}
    @GetMapping("/cloud/costs/regions") public Map<String,Object> cloudRegions(@RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return cloudCosts.regions(currency,from,to);}
    @GetMapping("/cloud/costs/daily") public Map<String,Object> cloudDaily(@RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return cloudCosts.daily(currency,from,to);}
    @GetMapping("/cloud/costs/insights") public Map<String,Object> cloudInsights(@RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return cloudCosts.insights(currency,from,to);}
    @GetMapping("/dashboard/overview") public Map<String,Object> overview(
        @RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency){return analytics.overview(currency);}
    @GetMapping("/analytics/monthly") public List<Map<String,Object>> monthly(
        @RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency){return analytics.monthly(currency);}
    @GetMapping("/analytics/services") public List<Map<String,Object>> services(
        @RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency){return analytics.services(currency);}
    @GetMapping("/analytics/anomalies") public List<Map<String,Object>> anomalies(
        @RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency){return analytics.anomalies(currency);}
    @GetMapping("/analytics/forecast") public Map<String,Object> forecast(
        @RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency){return analytics.forecast(currency);}
    @GetMapping("/insights") public List<Map<String,Object>> insights(
        @RequestParam(defaultValue="USD") @Pattern(regexp="[A-Za-z]{3}") String currency){return analytics.insights(currency);}
    @GetMapping("/billing/records") public List<BillingRecord> records(){return billing.findAllByOrderByDateDesc().stream().limit(100).toList();}
    @PostMapping(value="/billing/import", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String,Object> importCsv(@RequestParam("file") MultipartFile file) throws IOException {
        return billingService.importCsv(file);
    }
    @GetMapping("/budgets") public List<Budget> getBudgets(){return budgets.findAll();}
    @PostMapping("/budgets") public ResponseEntity<Budget> createBudget(@jakarta.validation.Valid @RequestBody BudgetRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(budgets.create(request));
    }
    @PutMapping("/budgets/{id}")
    public Budget updateBudget(@PathVariable long id, @jakarta.validation.Valid @RequestBody BudgetRequest request) {
        return budgets.update(id, request);
    }
    @DeleteMapping("/budgets/{id}")
    public ResponseEntity<Void> deleteBudget(@PathVariable long id) {
        budgets.delete(id);
        return ResponseEntity.noContent().build();
    }
}
