package com.cloudcost.service;

import com.cloudcost.model.BillingRecord;
import com.cloudcost.model.Budget;
import com.cloudcost.repository.BillingRecordRepository;
import com.cloudcost.repository.BudgetRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
public class AnalyticsService {
    private final BillingRecordRepository billing;
    private final BudgetRepository budgets;
    private final Clock clock;

    public AnalyticsService(BillingRecordRepository billing, BudgetRepository budgets, Clock clock) {
        this.billing = billing;
        this.budgets = budgets;
        this.clock = clock;
    }

    private List<BillingRecord> all() {
        return billing.findAll();
    }

    private List<BillingRecord> all(String currency) {
        return all().stream().filter(record -> record.getCurrency().equalsIgnoreCase(currency)).toList();
    }

    private BigDecimal sum(List<BillingRecord> rows) {
        return rows.stream().map(BillingRecord::getCost).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private YearMonth currentMonth() {
        return YearMonth.now(clock);
    }

    private List<BillingRecord> month(YearMonth month, String currency) {
        return all(currency).stream().filter(record -> YearMonth.from(record.getDate()).equals(month)).toList();
    }

    public List<String> currencies() {
        return all().stream().map(record -> record.getCurrency().toUpperCase())
            .distinct().sorted().toList();
    }

    public Map<String, Object> overview(String currency) {
        YearMonth now = currentMonth();
        BigDecimal current = sum(month(now, currency));
        BigDecimal previous = sum(month(now.minusMonths(1), currency));
        BigDecimal change = previous.signum() == 0 ? BigDecimal.ZERO :
            current.subtract(previous).multiply(BigDecimal.valueOf(100)).divide(previous, 2, RoundingMode.HALF_UP);
        return Map.of("currentMonthSpend", current, "previousMonthSpend", previous,
            "percentageChange", change, "recordCount", all(currency).size(), "currency", currency.toUpperCase());
    }

    public List<Map<String, Object>> monthly(String currency) {
        List<BillingRecord> rows = all(currency);
        if (rows.isEmpty()) return List.of();

        TreeMap<YearMonth, BigDecimal> grouped = rows.stream().collect(Collectors.groupingBy(
            record -> YearMonth.from(record.getDate()), TreeMap::new,
            Collectors.reducing(BigDecimal.ZERO, BillingRecord::getCost, BigDecimal::add)));

        YearMonth month = grouped.keySet().iterator().next();
        YearMonth lastMonth = grouped.lastKey();
        List<Map<String, Object>> result = new ArrayList<>();
        while (!month.isAfter(lastMonth)) {
            result.add(Map.of("month", month.toString(), "cost", grouped.getOrDefault(month, BigDecimal.ZERO)));
            month = month.plusMonths(1);
        }
        return result;
    }

    public List<Map<String, Object>> services(String currency) {
        Map<String, BigDecimal> grouped = all(currency).stream().collect(Collectors.groupingBy(
            BillingRecord::getService, TreeMap::new,
            Collectors.reducing(BigDecimal.ZERO, BillingRecord::getCost, BigDecimal::add)));
        return grouped.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
            .map(entry -> Map.<String, Object>of("service", entry.getKey(), "cost", entry.getValue())).toList();
    }

    public List<Map<String, Object>> anomalies(String currency) {
        List<BillingRecord> rows = all(currency);
        YearMonth latest = rows.stream().map(record -> YearMonth.from(record.getDate()))
            .max(Comparator.naturalOrder()).orElse(currentMonth());
        Map<String, BigDecimal> current = rows.stream()
            .filter(record -> YearMonth.from(record.getDate()).equals(latest))
            .collect(Collectors.groupingBy(BillingRecord::getService,
                Collectors.reducing(BigDecimal.ZERO, BillingRecord::getCost, BigDecimal::add)));
        Map<String, BigDecimal> previous = rows.stream()
            .filter(record -> YearMonth.from(record.getDate()).equals(latest.minusMonths(1)))
            .collect(Collectors.groupingBy(BillingRecord::getService,
                Collectors.reducing(BigDecimal.ZERO, BillingRecord::getCost, BigDecimal::add)));

        List<Map<String, Object>> result = new ArrayList<>();
        current.forEach((service, cost) -> {
            BigDecimal old = previous.getOrDefault(service, BigDecimal.ZERO);
            if (old.signum() > 0 && cost.compareTo(old.multiply(new BigDecimal("1.5"))) > 0) {
                BigDecimal percent = cost.subtract(old).multiply(BigDecimal.valueOf(100))
                    .divide(old, 2, RoundingMode.HALF_UP);
                result.add(Map.of("service", service, "currentSpend", cost, "previousSpend", old,
                    "increasePercent", percent, "severity",
                    percent.compareTo(new BigDecimal("100")) >= 0 ? "HIGH" : "MEDIUM"));
            }
        });
        return result;
    }

    public Map<String, Object> forecast(String currency) {
        List<Map<String, Object>> data = monthly(currency);
        if (data.isEmpty()) return Map.of("nextMonth", "N/A", "predictedSpend", BigDecimal.ZERO,
            "method", "Insufficient data", "currency", currency.toUpperCase());

        List<BigDecimal> values = data.stream().map(row -> (BigDecimal) row.get("cost")).toList();
        BigDecimal prediction;
        if (values.size() < 2) {
            prediction = values.get(values.size() - 1);
        } else {
            BigDecimal first = values.get(0);
            BigDecimal last = values.get(values.size() - 1);
            BigDecimal averageChange = last.subtract(first)
                .divide(BigDecimal.valueOf(values.size() - 1), 2, RoundingMode.HALF_UP);
            prediction = last.add(averageChange).max(BigDecimal.ZERO);
        }
        YearMonth lastMonth = YearMonth.parse((String) data.get(data.size() - 1).get("month"));
        return Map.of("nextMonth", lastMonth.plusMonths(1).toString(), "predictedSpend", prediction,
            "method", "Linear average change estimate", "currency", currency.toUpperCase());
    }

    public List<Map<String, Object>> insights(String currency) {
        List<Map<String, Object>> result = new ArrayList<>();
        List<Map<String, Object>> services = services(currency);
        if (!services.isEmpty()) {
            Map<String, Object> top = services.get(0);
            result.add(Map.of("title", "Largest cost area", "message", top.get("service") +
                " is your highest cumulative spend category at " + top.get("cost") + " " + currency.toUpperCase() + ".",
                "type", "INFO"));
        }
        for (Map<String, Object> anomaly : anomalies(currency)) {
            result.add(Map.of("title", "Unusual spending detected", "message", anomaly.get("service") +
                " increased by " + anomaly.get("increasePercent") + "% compared with the previous month. " +
                "Review usage and resource sizing.", "type", "WARNING"));
        }

        BigDecimal spend = sum(month(currentMonth(), currency));
        for (Budget budget : budgets.findAll()) {
            if (!budget.getCurrency().equalsIgnoreCase(currency)) continue;
            if (spend.compareTo(budget.getMonthlyLimit()) > 0) {
                result.add(Map.of("title", "Budget exceeded", "message", budget.getName() +
                    " is over its monthly limit. Current spend: " + spend + " " + currency.toUpperCase() + ".",
                    "type", "WARNING"));
            } else if (spend.compareTo(budget.getMonthlyLimit().multiply(new BigDecimal("0.8"))) > 0) {
                result.add(Map.of("title", "Budget nearing limit", "message", budget.getName() +
                    " has used more than 80% of its monthly limit.", "type", "CAUTION"));
            }
        }
        if (result.isEmpty()) result.add(Map.of("title", "No major issues detected",
            "message", "Import billing data to generate more detailed cost insights.", "type", "INFO"));
        return result;
    }
}
