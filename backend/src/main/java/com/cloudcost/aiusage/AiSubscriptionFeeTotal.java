package com.cloudcost.aiusage;

import java.math.BigDecimal;

public record AiSubscriptionFeeTotal(String currency, BigDecimal observedAmount, long observationCount) {}
