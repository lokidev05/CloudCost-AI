package com.cloudcost.aiusage;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/ai/analytics")
public class AiAnalyticsController {
    private final AiAnalyticsService analytics;

    public AiAnalyticsController(AiAnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/summary")
    public AiAnalyticsReport summary(@RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "UTC") String timeZone) {
        return analytics.report(from, to, timeZone);
    }

    @GetMapping("/events")
    public AiUsageEventPage events(@RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "UTC") String timeZone,
            @RequestParam(required = false) String providerId,
            @RequestParam(required = false) String modelId,
            @RequestParam(required = false) String sourceId,
            @PageableDefault(size = 25) Pageable pageable) {
        return AiUsageEventPage.from(analytics.events(from, to, timeZone, providerId, modelId, sourceId, pageable));
    }
}
