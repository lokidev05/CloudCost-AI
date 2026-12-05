package com.cloudcost.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "billing_records", indexes = {
    @Index(name = "idx_billing_date", columnList = "billing_date"),
    @Index(name = "idx_billing_service", columnList = "service_name")
})
public class BillingRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "billing_date", nullable = false)
    private LocalDate date;
    @Column(nullable = false, length = 40)
    private String provider;
    @Column(name = "service_name", nullable = false, length = 120)
    private String service;
    @Column(nullable = false, length = 80)
    private String region;
    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal usageAmount;
    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal cost;
    @Column(nullable = false, length = 8)
    private String currency;

    protected BillingRecord() {}
    public BillingRecord(LocalDate date, String provider, String service, String region,
                         BigDecimal usageAmount, BigDecimal cost, String currency) {
        this.date=date; this.provider=provider; this.service=service; this.region=region;
        this.usageAmount=usageAmount; this.cost=cost; this.currency=currency;
    }
    public Long getId(){return id;}
    public LocalDate getDate(){return date;}
    public String getProvider(){return provider;}
    public String getService(){return service;}
    public String getRegion(){return region;}
    public BigDecimal getUsageAmount(){return usageAmount;}
    public BigDecimal getCost(){return cost;}
    public String getCurrency(){return currency;}
}
