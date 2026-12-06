package com.cloudcost.cloud;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** Fixed-rule synthetic AWS-shaped data. No AWS SDK, credentials, or network calls. */
@Component
public class DemoBillingProvider implements BillingProvider {
    private static final String[] SERVICES = {"Amazon EC2", "Amazon S3", "Amazon RDS", "AWS Lambda",
        "Amazon CloudFront", "Amazon EBS", "Amazon VPC", "Amazon ECS"};
    private static final String[] REGIONS = {"us-east-1", "us-west-2", "eu-west-1", "ap-south-1"};
    private static final String[] USAGE = {"Compute", "Storage", "Database", "Requests", "Data transfer", "Storage", "Networking", "Containers"};
    private static final BigDecimal[] BASE = {new BigDecimal("420"), new BigDecimal("145"), new BigDecimal("260"),
        new BigDecimal("48"), new BigDecimal("82"), new BigDecimal("65"), new BigDecimal("32"), new BigDecimal("118")};
    private final List<CloudCostEntry> entries;

    public DemoBillingProvider(Clock clock) {
        LocalDate today = LocalDate.now(clock);
        YearMonth current = YearMonth.from(today);
        List<CloudCostEntry> rows = new ArrayList<>();
        for (int monthOffset = 11; monthOffset >= 0; monthOffset--) {
            YearMonth month = current.minusMonths(monthOffset);
            for (int s = 0; s < SERVICES.length; s++) {
                BigDecimal total = BASE[s].multiply(BigDecimal.valueOf(1 + (11 - monthOffset) * 0.018));
                // Deliberate, repeatable EC2 anomaly in the latest month.
                if (monthOffset == 0 && s == 0) total = total.multiply(new BigDecimal("1.85"));
                // Three deterministic line items per service reconcile to each monthly service total.
                BigDecimal[] shares = {new BigDecimal("0.50"), new BigDecimal("0.30"), new BigDecimal("0.20")};
                for (int part = 0; part < 3; part++) {
                    int regionIndex = (s + part + (11 - monthOffset)) % REGIONS.length;
                    int day = Math.min(new int[]{3, 12, 22}[part], month.lengthOfMonth());
                    if (month.equals(current)) day = Math.min(new int[]{Math.min(3, today.getDayOfMonth()), Math.min(12, today.getDayOfMonth()), today.getDayOfMonth()}[part], month.lengthOfMonth());
                    BigDecimal cost = total.multiply(shares[part]).setScale(2, RoundingMode.HALF_UP);
                    if (part == 2) cost = total.setScale(2, RoundingMode.HALF_UP)
                        .subtract(total.multiply(shares[0]).setScale(2, RoundingMode.HALF_UP))
                        .subtract(total.multiply(shares[1]).setScale(2, RoundingMode.HALF_UP));
                    rows.add(new CloudCostEntry(month.atDay(day), SERVICES[s], REGIONS[regionIndex], USAGE[s],
                        cost.multiply(new BigDecimal("2.4")).setScale(2, RoundingMode.HALF_UP), cost, "USD"));
                }
            }
        }
        entries = List.copyOf(rows);
    }

    @Override public String id() { return "demo"; }
    @Override public String displayName() { return "Demo billing provider"; }
    @Override public boolean simulated() { return true; }
    public List<CloudCostEntry> entries() { return entries; }
    @Override public BillingQueryResult query(BillingQuery query) {
        List<CloudCostEntry> matches = entries.stream()
            .filter(row -> !row.date().isBefore(query.startInclusive()) && row.date().isBefore(query.endExclusive())).toList();
        return new BillingQueryResult(matches, "USD");
    }
    @Override public ProviderStatus status() { return new ProviderStatus("DEMO_ACTIVE", "Synthetic demo billing data is active."); }
}
