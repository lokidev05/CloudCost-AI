package com.cloudcost.cloud;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class BillingProviderService {
    private final BillingProvider provider;
    private final String configuredProvider;

    public BillingProviderService(List<BillingProvider> providers, @Value("${cloudcost.billing.provider:demo}") String configuredProvider) {
        this.provider = providers.stream().filter(candidate -> candidate.id().equalsIgnoreCase(configuredProvider)).findFirst()
            .orElseGet(() -> providers.stream().filter(candidate -> candidate.id().equals("demo")).findFirst()
                .orElseThrow(() -> new IllegalStateException("No billing provider is available; demo provider is required as the fallback.")));
        this.configuredProvider = configuredProvider;
    }

    public Map<String, Object> providers() {
        return Map.of("activeProvider", provider.id(), "displayName", provider.displayName(),
            "simulated", provider.simulated(), "configuredProvider", configuredProvider,
            "availableProviders", List.of(Map.of("id", "demo", "simulated", true, "status", "ACTIVE"),
                Map.of("id", "aws", "simulated", false, "status", "NOT_IMPLEMENTED")));
    }

    private List<CloudCostEntry> filtered(String currency, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("from must be on or before to.");
        return provider.entries().stream().filter(e -> e.currency().equalsIgnoreCase(currency))
            .filter(e -> from == null || !e.date().isBefore(from)).filter(e -> to == null || !e.date().isAfter(to)).toList();
    }
    private BigDecimal sum(List<CloudCostEntry> rows) { return rows.stream().map(CloudCostEntry::cost).reduce(BigDecimal.ZERO, BigDecimal::add); }
    private Map<String, Object> envelope(Object data, String currency, LocalDate from, LocalDate to) {
        Map<String, Object> result = new LinkedHashMap<>(); result.put("provider", provider.id()); result.put("simulated", provider.simulated());
        result.put("currency", currency.toUpperCase(Locale.ROOT)); result.put("from", from); result.put("to", to); result.put("data", data); return result;
    }
    public Map<String, Object> overview(String currency, LocalDate from, LocalDate to) {
        List<CloudCostEntry> rows = filtered(currency, from, to);
        TreeMap<YearMonth, BigDecimal> months = group(rows);
        YearMonth last = months.isEmpty() ? null : months.lastKey();
        BigDecimal current = last == null ? BigDecimal.ZERO : months.get(last);
        BigDecimal previous = months.size() < 2 ? BigDecimal.ZERO : months.get(months.lowerKey(last));
        BigDecimal change = previous.signum() == 0 ? BigDecimal.ZERO : current.subtract(previous).multiply(BigDecimal.valueOf(100)).divide(previous, 2, RoundingMode.HALF_UP);
        return envelope(Map.of("totalSpend", sum(rows), "recordCount", rows.size(), "currentMonthSpend", current,
            "previousMonthSpend", previous, "percentageChange", change), currency, from, to);
    }
    private TreeMap<YearMonth, BigDecimal> group(List<CloudCostEntry> rows) {
        TreeMap<YearMonth, BigDecimal> result = new TreeMap<>();
        rows.forEach(e -> result.merge(YearMonth.from(e.date()), e.cost(), BigDecimal::add)); return result;
    }
    public Map<String,Object> monthly(String c, LocalDate f, LocalDate t) {
        TreeMap<YearMonth, BigDecimal> groups = group(filtered(c,f,t));
        List<Map<String,Object>> data = groups.entrySet().stream().map(e -> Map.<String,Object>of("month",e.getKey().toString(),"cost",e.getValue())).toList();
        return envelope(data,c,f,t);
    }
    public Map<String,Object> services(String c, LocalDate f, LocalDate t) { return aggregate(c,f,t,"service"); }
    public Map<String,Object> regions(String c, LocalDate f, LocalDate t) { return aggregate(c,f,t,"region"); }
    private Map<String,Object> aggregate(String c, LocalDate f, LocalDate t, String dimension) {
        Map<String,BigDecimal> totals = filtered(c,f,t).stream().collect(Collectors.groupingBy(
            e -> dimension.equals("service") ? e.service() : e.region(), TreeMap::new, Collectors.reducing(BigDecimal.ZERO,CloudCostEntry::cost,BigDecimal::add)));
        List<Map<String,Object>> data = totals.entrySet().stream().sorted(Map.Entry.<String,BigDecimal>comparingByValue().reversed())
            .map(e -> Map.<String,Object>of(dimension,e.getKey(),"cost",e.getValue())).toList(); return envelope(data,c,f,t);
    }
    public Map<String,Object> daily(String c, LocalDate f, LocalDate t) {
        TreeMap<LocalDate,BigDecimal> totals = new TreeMap<>(); filtered(c,f,t).forEach(e -> totals.merge(e.date(),e.cost(),BigDecimal::add));
        List<Map<String,Object>> data = totals.entrySet().stream().map(e -> Map.<String,Object>of("date",e.getKey().toString(),"cost",e.getValue())).toList();
        return envelope(data,c,f,t);
    }
    public Map<String,Object> insights(String c, LocalDate f, LocalDate t) {
        List<CloudCostEntry> rows = filtered(c,f,t); TreeMap<YearMonth,BigDecimal> months=group(rows);
        List<Map<String,Object>> data = new ArrayList<>();
        Map<String,BigDecimal> byMonthService = rows.stream().collect(Collectors.groupingBy(e -> YearMonth.from(e.date())+"|"+e.service(),Collectors.reducing(BigDecimal.ZERO,CloudCostEntry::cost,BigDecimal::add)));
        if (months.size() >= 2) { YearMonth last=months.lastKey(), prior=last.minusMonths(1); byMonthService.forEach((key,value)->{if(key.startsWith(last+"|")){String svc=key.substring(8);BigDecimal old=byMonthService.getOrDefault(prior+"|"+svc,BigDecimal.ZERO); if(old.signum()>0&&value.compareTo(old.multiply(new BigDecimal("1.5")))>0)data.add(Map.of("type","ANOMALY","service",svc,"currentSpend",value,"previousSpend",old,"increasePercent",value.subtract(old).multiply(BigDecimal.valueOf(100)).divide(old,2,RoundingMode.HALF_UP)));}}); }
        if (!months.isEmpty()) { List<BigDecimal> values=new ArrayList<>(months.values()); BigDecimal next=values.get(values.size()-1); String method="One month available; carries forward last month"; if(values.size()>1){next=next.add(values.get(values.size()-1).subtract(values.get(0)).divide(BigDecimal.valueOf(values.size()-1),2,RoundingMode.HALF_UP)).max(BigDecimal.ZERO);method="Linear average monthly change; illustrative estimate";} data.add(Map.of("type","FORECAST","nextMonth",months.lastKey().plusMonths(1).toString(),"predictedSpend",next,"method",method)); }
        return envelope(data,c,f,t);
    }
}
