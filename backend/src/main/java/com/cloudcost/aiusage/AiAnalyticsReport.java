package com.cloudcost.aiusage;

import java.time.LocalDate;
import java.util.List;

public record AiAnalyticsReport(LocalDate from, LocalDate to, String timeZone, AiUsageSummary summary,
                                List<AiUsageGroup> providers, List<AiUsageGroup> models,
                                List<AiUsageTrendPoint> daily, List<AiUsageTrendPoint> monthly,
                                List<AiCostBreakdown> costs, List<AiSubscriptionFeeTotal> subscriptionFees,
                                List<AiSubscriptionFeeView> recentSubscriptionFees,
                                List<AiAllowanceView> recentAllowances, List<AiSourceStatusView> sources) {}
