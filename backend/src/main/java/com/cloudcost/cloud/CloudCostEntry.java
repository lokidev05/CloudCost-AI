package com.cloudcost.cloud;

import java.math.BigDecimal;
import java.time.LocalDate;

/** service is the source provider label, retained verbatim (for AWS, the Cost Explorer SERVICE key). */
public record CloudCostEntry(LocalDate date, String service, String region, String usageCategory,
                             BigDecimal usageAmount, BigDecimal cost, String currency) {}
