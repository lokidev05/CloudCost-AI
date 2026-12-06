package com.cloudcost.cloud;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BillingProviderServiceTest {
    private DemoBillingProvider provider() { return new DemoBillingProvider(Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC)); }
    @Test void demoDataIsDeterministicHasEightServicesAndTwelveMonths() {
        var one=provider(); var two=provider();
        assertEquals(one.entries(),two.entries());
        assertEquals(8,one.entries().stream().map(CloudCostEntry::service).distinct().count());
        assertEquals(12,one.entries().stream().map(e->e.date().getYear()+"-"+e.date().getMonthValue()).distinct().count());
        assertTrue(one.entries().stream().allMatch(e->e.currency().equals("USD")));
    }
    @Test void totalsReconcileAndFiltersHandleEmptyAndInvalidRanges() {
        BillingProviderService service=new BillingProviderService(List.of(provider()),"demo");
        var overview=service.overview("USD",null,null);
        @SuppressWarnings("unchecked") List<java.util.Map<String,Object>> items=(List<java.util.Map<String,Object>>)service.services("USD",null,null).get("data");
        BigDecimal total=items.stream().map(i->(BigDecimal)i.get("cost")).reduce(BigDecimal.ZERO,BigDecimal::add);
        assertEquals(((java.util.Map<?,?>)overview.get("data")).get("totalSpend"), total);
        assertTrue(((List<?>)service.monthly("EUR",null,null).get("data")).isEmpty());
        LocalDate day=LocalDate.parse("2026-12-03");
        @SuppressWarnings("unchecked") List<java.util.Map<String,Object>> daily=(List<java.util.Map<String,Object>>)service.daily("USD",day,day).get("data");
        BigDecimal expected=provider().entries().stream().filter(e->e.date().equals(day)).map(CloudCostEntry::cost).reduce(BigDecimal.ZERO,BigDecimal::add);
        assertEquals(1,daily.size());
        assertEquals(expected,daily.get(0).get("cost"));
        assertThrows(IllegalArgumentException.class,()->service.daily("USD",LocalDate.parse("2026-12-07"),LocalDate.parse("2026-12-01")));
    }
    @Test void providerIsExplicitlyDemo() {
        assertEquals("demo",provider().id());
        assertTrue(provider().simulated());
    }
    @Test void insightOutputIncludesControlledAnomalyAndIllustrativeForecast() {
        BillingProviderService service=new BillingProviderService(List.of(provider()),"demo");
        @SuppressWarnings("unchecked") List<java.util.Map<String,Object>> data=(List<java.util.Map<String,Object>>)service.insights("USD",null,null).get("data");
        assertTrue(data.stream().anyMatch(item->"ANOMALY".equals(item.get("type"))&&"Amazon EC2".equals(item.get("service"))));
        assertTrue(data.stream().anyMatch(item->"FORECAST".equals(item.get("type"))&&"2027-01".equals(item.get("nextMonth"))));
    }
}
