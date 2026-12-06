package com.cloudcost.cloud;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class BillingProviderService {
    private final BillingProvider provider;
    private final String configuredProvider;
    private final Clock clock;
    private record CachedQuery(long loadedAtMillis, BillingQueryResult result) {}
    private final ConcurrentMap<BillingQuery, CachedQuery> awsQueryCache = new ConcurrentHashMap<>();
    private static final long AWS_CACHE_TTL_MILLIS = 15 * 60 * 1000L;

    @Autowired
    public BillingProviderService(List<BillingProvider> providers, @Value("${cloudcost.billing.provider:demo}") String configuredProvider, Clock clock) {
        this.provider = providers.stream().filter(candidate -> candidate.id().equalsIgnoreCase(configuredProvider)).findFirst()
            .orElseThrow(() -> new IllegalStateException("Configured billing provider '" + configuredProvider + "' is unavailable."));
        this.configuredProvider = configuredProvider;
        this.clock = clock;
    }

    public BillingProviderService(List<BillingProvider> providers, String configuredProvider) {
        this(providers, configuredProvider, Clock.systemUTC());
    }

    public Map<String, Object> providers() {
        List<Map<String, Object>> available = new ArrayList<>();
        available.add(Map.of("id", "demo", "simulated", true, "status", "AVAILABLE"));
        available.add(Map.of("id", "aws", "simulated", false, "status", provider.id().equals("aws") ? provider.status().code() : "NOT_SELECTED"));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("activeProvider", provider.id()); response.put("displayName", provider.displayName());
        response.put("simulated", provider.simulated()); response.put("configuredProvider", configuredProvider);
        response.put("status", provider.status().code()); response.put("message", provider.status().message());
        response.put("reportedCurrency", provider.reportedCurrency()); response.put("availableProviders", available);
        return response;
    }

    private record Range(LocalDate from, LocalDate to) {
        LocalDate endExclusive() { return to.plusDays(1); }
    }
    private Range range(LocalDate from, LocalDate to, boolean dailyDefault) {
        LocalDate today = LocalDate.now(clock);
        LocalDate defaultFrom = dailyDefault ? today.minusDays(29) : YearMonth.from(today).minusMonths(11).atDay(1);
        LocalDate start = from == null ? defaultFrom : from;
        LocalDate end = to == null ? today : to;
        if (start.isAfter(end)) throw new IllegalArgumentException("from must be on or before to.");
        return new Range(start, end);
    }

    private BillingQueryResult query(String currency, Range range, BillingGranularity granularity, BillingGrouping grouping) {
        BillingQuery request = new BillingQuery(range.from(), range.endExclusive(), granularity, grouping);
        BillingQueryResult result = provider.simulated() ? provider.query(request) : cachedAwsQuery(request);
        String actual = result.currency();
        if (actual != null && !actual.equalsIgnoreCase(currency)) {
            if (provider.simulated()) return new BillingQueryResult(List.of(), currency.toUpperCase(Locale.ROOT));
            throw new UnsupportedBillingCurrencyException(currency.toUpperCase(Locale.ROOT), actual);
        }
        return result;
    }

    private BillingQueryResult cachedAwsQuery(BillingQuery request) {
        long now = clock.millis();
        CachedQuery cached = awsQueryCache.compute(request, (key, previous) ->
            previous != null && now - previous.loadedAtMillis() < AWS_CACHE_TTL_MILLIS
                ? previous : new CachedQuery(now, provider.query(key)));
        if (awsQueryCache.size() > 128) {
            awsQueryCache.entrySet().removeIf(entry -> now - entry.getValue().loadedAtMillis() >= AWS_CACHE_TTL_MILLIS);
            if (awsQueryCache.size() > 128) awsQueryCache.keySet().stream().findAny().ifPresent(awsQueryCache::remove);
        }
        return cached.result();
    }

    private Map<String, Object> envelope(Object data, String requestedCurrency, String actualCurrency, Range range) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("provider", provider.id()); result.put("simulated", provider.simulated());
        result.put("currency", actualCurrency); result.put("requestedCurrency", requestedCurrency.toUpperCase(Locale.ROOT));
        result.put("from", range.from()); result.put("to", range.to()); result.put("data", data);
        return result;
    }

    private BigDecimal sum(List<CloudCostEntry> rows) {
        return rows.stream().map(CloudCostEntry::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    private TreeMap<YearMonth, BigDecimal> monthTotals(List<CloudCostEntry> rows) {
        TreeMap<YearMonth, BigDecimal> result = new TreeMap<>();
        rows.forEach(row -> result.merge(YearMonth.from(row.date()), row.cost(), BigDecimal::add));
        return result;
    }

    public Map<String, Object> overview(String currency, LocalDate from, LocalDate to) {
        Range range = range(from, to, false);
        BillingQueryResult result = query(currency, range, BillingGranularity.MONTHLY, BillingGrouping.NONE);
        TreeMap<YearMonth, BigDecimal> months = monthTotals(result.entries());
        YearMonth latest = months.isEmpty() ? null : months.lastKey();
        BigDecimal current = latest == null ? BigDecimal.ZERO : months.get(latest);
        BigDecimal previous = latest == null ? BigDecimal.ZERO : months.getOrDefault(latest.minusMonths(1), BigDecimal.ZERO);
        BigDecimal change = previous.signum() == 0 ? BigDecimal.ZERO : current.subtract(previous).multiply(BigDecimal.valueOf(100)).divide(previous, 2, RoundingMode.HALF_UP);
        return envelope(Map.of("totalSpend", sum(result.entries()), "recordCount", result.entries().size(),
            "currentMonthSpend", current, "previousMonthSpend", previous, "percentageChange", change), currency, result.currency(), range);
    }

    public Map<String, Object> monthly(String currency, LocalDate from, LocalDate to) {
        Range range = range(from, to, false);
        BillingQueryResult result = query(currency, range, BillingGranularity.MONTHLY, BillingGrouping.NONE);
        List<Map<String, Object>> data = monthTotals(result.entries()).entrySet().stream()
            .map(e -> Map.<String, Object>of("month", e.getKey().toString(), "cost", e.getValue())).toList();
        return envelope(data, currency, result.currency(), range);
    }

    public Map<String, Object> services(String currency, LocalDate from, LocalDate to) {
        return grouped(currency, from, to, BillingGrouping.SERVICE, "service");
    }
    public Map<String, Object> regions(String currency, LocalDate from, LocalDate to) {
        return grouped(currency, from, to, BillingGrouping.REGION, "region");
    }
    private Map<String, Object> grouped(String currency, LocalDate from, LocalDate to, BillingGrouping grouping, String key) {
        Range range = range(from, to, false);
        BillingQueryResult result = query(currency, range, BillingGranularity.MONTHLY, grouping);
        Map<String, BigDecimal> totals = result.entries().stream().collect(Collectors.groupingBy(
            entry -> grouping == BillingGrouping.SERVICE ? entry.service() : entry.region(), TreeMap::new,
            Collectors.reducing(BigDecimal.ZERO, CloudCostEntry::cost, BigDecimal::add)));
        List<Map<String, Object>> data = totals.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
            .map(e -> Map.<String, Object>of(key, e.getKey(), "cost", e.getValue())).toList();
        return envelope(data, currency, result.currency(), range);
    }

    public Map<String, Object> daily(String currency, LocalDate from, LocalDate to) {
        Range range = range(from, to, true);
        BillingQueryResult result = query(currency, range, BillingGranularity.DAILY, BillingGrouping.NONE);
        TreeMap<LocalDate, BigDecimal> totals = new TreeMap<>();
        result.entries().forEach(row -> totals.merge(row.date(), row.cost(), BigDecimal::add));
        List<Map<String, Object>> data = totals.entrySet().stream()
            .map(e -> Map.<String, Object>of("date", e.getKey().toString(), "cost", e.getValue())).toList();
        return envelope(data, currency, result.currency(), range);
    }

    public Map<String, Object> insights(String currency, LocalDate from, LocalDate to) {
        Range range = range(from, to, false);
        BillingQueryResult totals = query(currency, range, BillingGranularity.MONTHLY, BillingGrouping.NONE);
        BillingQueryResult byService = query(currency, range, BillingGranularity.MONTHLY, BillingGrouping.SERVICE);
        TreeMap<YearMonth, BigDecimal> monthly = monthTotals(totals.entries());
        TreeMap<YearMonth, Map<String, BigDecimal>> serviceMonths = new TreeMap<>();
        byService.entries().forEach(entry -> serviceMonths.computeIfAbsent(YearMonth.from(entry.date()), ignored -> new TreeMap<>())
            .merge(entry.service(), entry.cost(), BigDecimal::add));
        List<Map<String, Object>> data = new ArrayList<>();
        if (monthly.size() >= 2) {
            YearMonth latest = monthly.lastKey(), previous = latest.minusMonths(1);
            serviceMonths.getOrDefault(latest, Map.of()).forEach((service, amount) -> {
                BigDecimal old = serviceMonths.getOrDefault(previous, Map.of()).getOrDefault(service, BigDecimal.ZERO);
                if (old.signum() > 0 && amount.compareTo(old.multiply(new BigDecimal("1.5"))) > 0) {
                    data.add(Map.of("type", "ANOMALY", "service", service, "currentSpend", amount, "previousSpend", old,
                        "increasePercent", amount.subtract(old).multiply(BigDecimal.valueOf(100)).divide(old, 2, RoundingMode.HALF_UP)));
                }
            });
        }
        if (!monthly.isEmpty()) {
            List<BigDecimal> values = new ArrayList<>(monthly.values());
            BigDecimal predicted = values.get(values.size() - 1);
            String method = "One month available; carries forward last month";
            if (values.size() > 1) {
                predicted = predicted.add(values.get(values.size() - 1).subtract(values.get(0))
                    .divide(BigDecimal.valueOf(values.size() - 1), 2, RoundingMode.HALF_UP)).max(BigDecimal.ZERO);
                method = provider.simulated() ? "Illustrative linear average monthly change" : "Linear average monthly change; not an AWS forecast";
            }
            data.add(Map.of("type", "FORECAST", "nextMonth", monthly.lastKey().plusMonths(1).toString(),
                "predictedSpend", predicted, "method", method));
        }
        return envelope(data, currency, totals.currency(), range);
    }
}
