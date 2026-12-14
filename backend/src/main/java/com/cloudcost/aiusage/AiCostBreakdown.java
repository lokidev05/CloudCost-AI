package com.cloudcost.aiusage;

import java.math.BigDecimal;

public record AiCostBreakdown(String providerId, String modelId, String currency, AiCostKind kind,
                              BigDecimal amount, long observationCount) {}
