package com.cloudcost.controller;

import com.cloudcost.dto.BudgetRequest;
import com.cloudcost.model.*;
import com.cloudcost.repository.*;
import com.cloudcost.service.*;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ApiController {
    private final BillingRecordRepository billing;
    private final BudgetRepository budgets;
    private final BillingService billingService;
    private final AnalyticsService analytics;
    public ApiController(BillingRecordRepository billing, BudgetRepository budgets,
                         BillingService billingService, AnalyticsService analytics) {
        this.billing=billing; this.budgets=budgets; this.billingService=billingService; this.analytics=analytics;
    }
    @GetMapping("/health") public Map<String,String> health(){return Map.of("status","UP","application","CloudCost AI");}
    @GetMapping("/dashboard/overview") public Map<String,Object> overview(){return analytics.overview();}
    @GetMapping("/analytics/monthly") public List<Map<String,Object>> monthly(){return analytics.monthly();}
    @GetMapping("/analytics/services") public List<Map<String,Object>> services(){return analytics.services();}
    @GetMapping("/analytics/anomalies") public List<Map<String,Object>> anomalies(){return analytics.anomalies();}
    @GetMapping("/analytics/forecast") public Map<String,Object> forecast(){return analytics.forecast();}
    @GetMapping("/insights") public List<Map<String,Object>> insights(){return analytics.insights();}
    @GetMapping("/billing/records") public List<BillingRecord> records(){return billing.findAllByOrderByDateDesc().stream().limit(100).toList();}
    @PostMapping(value="/billing/import", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String,Object> importCsv(@RequestParam("file") MultipartFile file) throws IOException {
        return billingService.importCsv(file);
    }
    @GetMapping("/budgets") public List<Budget> getBudgets(){return budgets.findAll();}
    @PostMapping("/budgets") public ResponseEntity<Budget> createBudget(@Valid @RequestBody BudgetRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(budgets.save(new Budget(
            request.name(),request.monthlyLimit(),request.currency().toUpperCase())));
    }
}
