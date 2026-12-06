package com.cloudcost.cloud;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.costexplorer.CostExplorerClient;
import software.amazon.awssdk.services.costexplorer.model.DateInterval;
import software.amazon.awssdk.services.costexplorer.model.GetCostAndUsageRequest;
import software.amazon.awssdk.services.costexplorer.model.GetCostAndUsageResponse;
import software.amazon.awssdk.services.costexplorer.model.Group;
import software.amazon.awssdk.services.costexplorer.model.GroupDefinition;
import software.amazon.awssdk.services.costexplorer.model.MetricValue;
import software.amazon.awssdk.services.costexplorer.model.ResultByTime;
import software.amazon.awssdk.services.costexplorer.model.GroupDefinitionType;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AwsCostExplorerProviderTest {
    private final CostExplorerClient client = mock(CostExplorerClient.class);
    private final AwsCredentialsProvider credentials = mock(AwsCredentialsProvider.class);
    private final AwsCostExplorerProvider provider = new AwsCostExplorerProvider(client, credentials);

    private ResultByTime result(String start, String amount, String unit, String service) {
        var metric = MetricValue.builder().amount(amount).unit(unit).build();
        ResultByTime.Builder builder = ResultByTime.builder().timePeriod(DateInterval.builder().start(start).end(LocalDate.parse(start).plusDays(1).toString()).build());
        if (service == null) builder.total(Map.of("UnblendedCost", metric));
        else builder.groups(Group.builder().keys(service).metrics(Map.of("UnblendedCost", metric)).build());
        return builder.build();
    }
    private GetCostAndUsageResponse page(String token, ResultByTime... rows) {
        return GetCostAndUsageResponse.builder().nextPageToken(token).resultsByTime(rows).build();
    }
    private BillingQuery query(BillingGranularity granularity, BillingGrouping grouping) {
        return new BillingQuery(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-12-01"), granularity, grouping);
    }

    @Test void mapsServiceGroupsAndFollowsNextPageToken() {
        when(credentials.resolveCredentials()).thenReturn(AwsBasicCredentials.create("fake", "fake"));
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class)))
            .thenReturn(page("token-2", result("2026-11-01", "12.345", "USD", "Amazon Elastic Compute Cloud - Compute")))
            .thenReturn(page(null, result("2026-11-01", "4.00", "USD", "Amazon Simple Storage Service")));

        BillingQueryResult actual = provider.query(query(BillingGranularity.MONTHLY, BillingGrouping.SERVICE));
        ArgumentCaptor<GetCostAndUsageRequest> captor = ArgumentCaptor.forClass(GetCostAndUsageRequest.class);
        verify(client, times(2)).getCostAndUsage(captor.capture());
        assertEquals("2026-11-01", captor.getAllValues().get(0).timePeriod().start());
        assertEquals("2026-12-01", captor.getAllValues().get(0).timePeriod().end());
        assertEquals("SERVICE", captor.getAllValues().get(0).groupBy().get(0).key());
        assertEquals(GroupDefinitionType.DIMENSION, captor.getAllValues().get(0).groupBy().get(0).type());
        assertEquals("token-2", captor.getAllValues().get(1).nextPageToken());
        assertEquals("UnblendedCost", captor.getAllValues().get(0).metrics().get(0));
        assertEquals("USD", actual.currency());
        assertEquals(List.of("Amazon Elastic Compute Cloud - Compute", "Amazon Simple Storage Service"),
            actual.entries().stream().map(CloudCostEntry::service).toList());
        assertEquals(new BigDecimal("12.345"), actual.entries().get(0).cost());
        assertEquals("AWS_CONNECTED", provider.status().code());
    }

    @Test void mapsDailyTotalsAndUsesTheActualReturnedCurrency() {
        when(credentials.resolveCredentials()).thenReturn(AwsBasicCredentials.create("fake", "fake"));
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class)))
            .thenReturn(page(null, result("2026-11-01", "0", "EUR", null)));
        BillingQueryResult result = provider.query(query(BillingGranularity.DAILY, BillingGrouping.NONE));
        assertEquals("EUR", result.currency());
        assertEquals(new BigDecimal("0"), result.entries().get(0).cost());
        ArgumentCaptor<GetCostAndUsageRequest> captor = ArgumentCaptor.forClass(GetCostAndUsageRequest.class);
        verify(client).getCostAndUsage(captor.capture());
        assertEquals("DAILY", captor.getValue().granularityAsString());
        assertTrue(captor.getValue().groupBy().isEmpty());
    }

    @Test void handlesEmptyResponseWithoutInventingCurrency() {
        when(credentials.resolveCredentials()).thenReturn(AwsBasicCredentials.create("fake", "fake"));
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class))).thenReturn(page(null));
        BillingQueryResult result = provider.query(query(BillingGranularity.MONTHLY, BillingGrouping.NONE));
        assertTrue(result.entries().isEmpty());
        assertNull(result.currency());
        assertEquals("AWS_CONNECTED", provider.status().code());
    }

    @Test void optionalBillingViewArnIsPassedForResourceScopedIam() {
        var scopedProvider = new AwsCostExplorerProvider(client, credentials, "arn:aws:billing::123456789012:billingview/view-1");
        when(credentials.resolveCredentials()).thenReturn(AwsBasicCredentials.create("fake", "fake"));
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class))).thenReturn(page(null));
        scopedProvider.query(query(BillingGranularity.MONTHLY, BillingGrouping.NONE));
        ArgumentCaptor<GetCostAndUsageRequest> captor = ArgumentCaptor.forClass(GetCostAndUsageRequest.class);
        verify(client).getCostAndUsage(captor.capture());
        assertEquals("arn:aws:billing::123456789012:billingview/view-1", captor.getValue().billingViewArn());
        scopedProvider.close();
    }

    @Test void missingCredentialsIsReportedWithoutCallingAws() {
        when(credentials.resolveCredentials()).thenThrow(SdkClientException.create("No credentials available"));
        BillingProviderException error = assertThrows(BillingProviderException.class,
            () -> provider.query(query(BillingGranularity.MONTHLY, BillingGrouping.NONE)));
        assertEquals("AWS_AUTHENTICATION_REQUIRED", error.code());
        assertEquals("AWS_AUTHENTICATION_REQUIRED", provider.status().code());
        verifyNoInteractions(client);
    }

    @Test void mapsAccessDeniedThrottlingInvalidTokensAndTransportFailuresSafely() {
        when(credentials.resolveCredentials()).thenReturn(AwsBasicCredentials.create("fake", "fake"));
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class))).thenThrow(serviceError("AccessDeniedException", 403));
        assertEquals("AWS_ACCESS_DENIED", assertThrows(BillingProviderException.class,
            () -> provider.query(query(BillingGranularity.MONTHLY, BillingGrouping.NONE))).code());
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class))).thenThrow(serviceError("LimitExceededException", 400));
        assertEquals("AWS_THROTTLED", assertThrows(BillingProviderException.class,
            () -> provider.query(query(BillingGranularity.MONTHLY, BillingGrouping.NONE))).code());
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class))).thenThrow(serviceError("UnrecognizedClientException", 403));
        assertEquals("AWS_AUTHENTICATION_REQUIRED", assertThrows(BillingProviderException.class,
            () -> provider.query(query(BillingGranularity.MONTHLY, BillingGrouping.NONE))).code());
        when(client.getCostAndUsage(any(GetCostAndUsageRequest.class))).thenThrow(SdkClientException.create("private network detail"));
        BillingProviderException network = assertThrows(BillingProviderException.class,
            () -> provider.query(query(BillingGranularity.MONTHLY, BillingGrouping.NONE)));
        assertEquals("AWS_UNAVAILABLE", network.code());
        assertFalse(network.getMessage().contains("private network detail"));
    }

    private AwsServiceException serviceError(String code, int status) {
        return AwsServiceException.builder().statusCode(status)
            .awsErrorDetails(AwsErrorDetails.builder().errorCode(code).build()).build();
    }
}
