package com.cloudcost.cloud;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BillingProviderSelectionTest {
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC);
    @Test void demoIsSelectedByDefaultAndReportsSimulation() {
        DemoBillingProvider demo = new DemoBillingProvider(clock);
        BillingProviderService service = new BillingProviderService(List.of(demo), "demo", clock);
        assertEquals("demo", service.providers().get("activeProvider"));
        assertEquals(true, service.providers().get("simulated"));
        assertEquals("DEMO_ACTIVE", service.providers().get("status"));
    }

    @Test void awsSelectionDoesNotFallBackToDemoOrRequestCostsUntilNeeded() {
        DemoBillingProvider demo = mock(DemoBillingProvider.class);
        when(demo.id()).thenReturn("demo");
        BillingProvider aws = mock(BillingProvider.class);
        when(aws.id()).thenReturn("aws"); when(aws.displayName()).thenReturn("AWS Cost Explorer");
        when(aws.status()).thenReturn(new ProviderStatus("AWS_AUTHENTICATION_REQUIRED", "Configure credentials."));
        when(aws.query(any())).thenThrow(new BillingProviderException("AWS_AUTHENTICATION_REQUIRED", "Configure credentials.",
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
        BillingProviderService service = new BillingProviderService(List.of(demo, aws), "aws", clock);
        clearInvocations(demo);
        assertEquals("aws", service.providers().get("activeProvider"));
        assertEquals(false, service.providers().get("simulated"));
        assertThrows(BillingProviderException.class, () -> service.monthly("USD", null, null));
        verify(aws).query(any());
        verify(demo, never()).query(any());
    }

    @Test void awsReturnedCurrencyMustMatchRequestedCurrency() {
        BillingProvider aws = mock(BillingProvider.class);
        when(aws.id()).thenReturn("aws"); when(aws.displayName()).thenReturn("AWS Cost Explorer");
        when(aws.query(any())).thenReturn(new BillingQueryResult(List.of(new CloudCostEntry(LocalDate.parse("2026-12-01"),
            "Amazon RDS", "All regions", "UnblendedCost", BigDecimal.ZERO, new BigDecimal("4.00"), "USD")), "USD"));
        BillingProviderService service = new BillingProviderService(List.of(aws), "aws", clock);
        UnsupportedBillingCurrencyException error = assertThrows(UnsupportedBillingCurrencyException.class,
            () -> service.monthly("EUR", null, null));
        assertEquals("USD", error.actualCurrency());
        assertEquals("UNSUPPORTED_CURRENCY", error.code());
    }

    @Test void matchingAwsRequestsAreCachedToReduceCostExplorerCalls() {
        BillingProvider aws = mock(BillingProvider.class);
        when(aws.id()).thenReturn("aws"); when(aws.displayName()).thenReturn("AWS Cost Explorer");
        when(aws.query(any())).thenReturn(new BillingQueryResult(List.of(), "USD"));
        BillingProviderService service = new BillingProviderService(List.of(aws), "aws", clock);
        service.monthly("USD", null, null);
        service.overview("USD", null, null);
        verify(aws, times(1)).query(any());
    }

    @Test void unknownConfiguredProviderFailsInsteadOfSilentlySelectingDemo() {
        assertThrows(IllegalStateException.class, () -> new BillingProviderService(List.of(new DemoBillingProvider(clock)), "aws", clock));
    }
}
