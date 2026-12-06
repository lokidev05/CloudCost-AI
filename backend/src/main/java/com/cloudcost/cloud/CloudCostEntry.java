package com.cloudcost.cloud;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CloudCostEntry(LocalDate date, String service, String region, String usageCategory,
                             BigDecimal usageAmount, BigDecimal cost, String currency) {}
