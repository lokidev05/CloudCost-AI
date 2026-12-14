package com.cloudcost.aiusage;

import java.time.Instant;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

public record AiAnalyticsRange(LocalDate from, LocalDate to, ZoneId zone, Instant startInclusive,
                               Instant endExclusive) {
    public static AiAnalyticsRange create(LocalDate from, LocalDate to, String timeZone, Clock clock) {
        ZoneId zone;
        try {
            zone = ZoneId.of(timeZone == null || timeZone.isBlank() ? "UTC" : timeZone);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("timeZone must be a valid IANA time zone.");
        }
        LocalDate today = LocalDate.now(clock.withZone(zone));
        LocalDate actualTo = to == null ? today : to;
        LocalDate actualFrom = from == null ? actualTo.minusDays(29) : from;
        if (actualFrom.isAfter(actualTo)) {
            throw new IllegalArgumentException("from must be on or before to.");
        }
        return new AiAnalyticsRange(actualFrom, actualTo, zone,
            actualFrom.atStartOfDay(zone).toInstant(), actualTo.plusDays(1).atStartOfDay(zone).toInstant());
    }
}
