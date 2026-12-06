package com.cloudcost.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "budgets")
public class Budget {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable=false)
    private String name;
    @Column(name="monthly_limit", nullable=false, precision=18, scale=2)
    private BigDecimal monthlyLimit;
    @Column(nullable=false, length=8)
    private String currency;
    @Column(name="created_at", nullable=false)
    private LocalDateTime createdAt;

    protected Budget() {}
    public Budget(String name, BigDecimal monthlyLimit, String currency) {
        this.name=name; this.monthlyLimit=monthlyLimit; this.currency=currency;
        this.createdAt=LocalDateTime.now();
    }
    public void update(String name, BigDecimal monthlyLimit, String currency) {
        this.name=name; this.monthlyLimit=monthlyLimit; this.currency=currency;
    }
    public Long getId(){return id;}
    public String getName(){return name;}
    public BigDecimal getMonthlyLimit(){return monthlyLimit;}
    public String getCurrency(){return currency;}
    public LocalDateTime getCreatedAt(){return createdAt;}
}
