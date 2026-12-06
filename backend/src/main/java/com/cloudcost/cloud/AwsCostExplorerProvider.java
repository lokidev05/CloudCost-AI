package com.cloudcost.cloud;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.costexplorer.CostExplorerClient;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.services.costexplorer.model.DateInterval;
import software.amazon.awssdk.services.costexplorer.model.GetCostAndUsageRequest;
import software.amazon.awssdk.services.costexplorer.model.GetCostAndUsageResponse;
import software.amazon.awssdk.services.costexplorer.model.Group;
import software.amazon.awssdk.services.costexplorer.model.GroupDefinition;
import software.amazon.awssdk.services.costexplorer.model.MetricValue;
import software.amazon.awssdk.services.costexplorer.model.ResultByTime;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/** Real Cost Explorer reader. Constructing this provider makes no request; queries happen on API demand only. */
public class AwsCostExplorerProvider implements BillingProvider {
    private static final Logger log = LoggerFactory.getLogger(AwsCostExplorerProvider.class);
    private static final String METRIC = "UnblendedCost";
    private final CostExplorerClient client;
    private final AwsCredentialsProvider credentialsProvider;
    private final String billingViewArn;
    private final AtomicReference<String> reportedCurrency = new AtomicReference<>();
    private final AtomicReference<ProviderStatus> status = new AtomicReference<>(
        new ProviderStatus("AWS_AUTHENTICATION_REQUIRED", "AWS credentials have not been validated. Configure the AWS SDK credential chain."));

    public AwsCostExplorerProvider(CostExplorerClient client, AwsCredentialsProvider credentialsProvider) {
        this(client, credentialsProvider, "");
    }

    public AwsCostExplorerProvider(CostExplorerClient client, AwsCredentialsProvider credentialsProvider, String billingViewArn) {
        this.client = client;
        this.credentialsProvider = credentialsProvider;
        this.billingViewArn = billingViewArn == null ? "" : billingViewArn.trim();
    }

    @Override public String id() { return "aws"; }
    @Override public String displayName() { return "AWS Cost Explorer"; }
    @Override public boolean simulated() { return false; }
    @Override public ProviderStatus status() { return status.get(); }
    @Override public String reportedCurrency() { return reportedCurrency.get(); }

    @Override public BillingQueryResult query(BillingQuery query) {
        try {
            credentialsProvider.resolveCredentials();
            status.set(new ProviderStatus("AWS_CONFIGURED", "AWS credentials are available; Cost Explorer has not yet been confirmed."));
        } catch (SdkClientException ex) {
            status.set(new ProviderStatus("AWS_AUTHENTICATION_REQUIRED", "AWS credentials are unavailable or expired. Configure an AWS CLI profile, environment credentials, or an IAM role."));
            throw new BillingProviderException("AWS_AUTHENTICATION_REQUIRED", status.get().message(), HttpStatus.SERVICE_UNAVAILABLE);
        }

        List<CloudCostEntry> entries = new ArrayList<>();
        String currency = null;
        String nextPageToken = null;
        try {
            do {
                GetCostAndUsageRequest.Builder request = GetCostAndUsageRequest.builder()
                    .timePeriod(DateInterval.builder().start(query.startInclusive().toString()).end(query.endExclusive().toString()).build())
                    .granularity(query.granularity().name()).metrics(METRIC);
                if (!billingViewArn.isBlank()) request.billingViewArn(billingViewArn);
                if (query.grouping() != BillingGrouping.NONE) {
                    request.groupBy(GroupDefinition.builder().type("DIMENSION").key(query.grouping().awsDimension()).build());
                }
                if (nextPageToken != null && !nextPageToken.isBlank()) request.nextPageToken(nextPageToken);
                GetCostAndUsageResponse response = client.getCostAndUsage(request.build());
                for (ResultByTime period : response.resultsByTime()) {
                    LocalDate date = LocalDate.parse(period.timePeriod().start());
                    if (query.grouping() == BillingGrouping.NONE) {
                        MetricValue metric = period.total().get(METRIC);
                        if (metric != null) {
                            currency = currency(currency, metric.unit());
                            entries.add(new CloudCostEntry(date, "All services", "All regions", "UnblendedCost",
                                BigDecimal.ZERO, new BigDecimal(metric.amount()), metric.unit()));
                        }
                    } else {
                        for (Group group : period.groups()) {
                            MetricValue metric = group.metrics().get(METRIC);
                            if (metric == null || group.keys().isEmpty()) continue;
                            currency = currency(currency, metric.unit());
                            String label = group.keys().get(0);
                            String service = query.grouping() == BillingGrouping.SERVICE ? label : "All services";
                            String region = query.grouping() == BillingGrouping.REGION ? label : "All regions";
                            entries.add(new CloudCostEntry(date, service, region, "UnblendedCost", BigDecimal.ZERO,
                                new BigDecimal(metric.amount()), metric.unit()));
                        }
                    }
                }
                nextPageToken = response.nextPageToken();
            } while (nextPageToken != null && !nextPageToken.isBlank());
            status.set(new ProviderStatus("AWS_CONNECTED", "Cost Explorer responded successfully. Costs may be estimated or delayed."));
            if (currency != null) reportedCurrency.set(currency);
            return new BillingQueryResult(entries, currency);
        } catch (BillingProviderException ex) {
            throw ex;
        } catch (AwsServiceException ex) {
            throw mapServiceError(ex);
        } catch (SdkClientException ex) {
            status.set(new ProviderStatus("AWS_UNAVAILABLE", "Could not reach AWS Cost Explorer. Retry after checking network access."));
            log.warn("AWS Cost Explorer request failed at the SDK transport layer.");
            throw new BillingProviderException("AWS_UNAVAILABLE", status.get().message(), HttpStatus.SERVICE_UNAVAILABLE);
        } catch (RuntimeException ex) {
            log.warn("AWS Cost Explorer response could not be processed.");
            status.set(new ProviderStatus("AWS_UNAVAILABLE", "AWS returned a response that could not be processed."));
            throw new BillingProviderException("AWS_RESPONSE_INVALID", status.get().message(), HttpStatus.BAD_GATEWAY);
        }
    }

    private String currency(String existing, String returned) {
        if (returned == null || returned.isBlank()) return existing;
        if (existing != null && !existing.equalsIgnoreCase(returned)) {
            throw new BillingProviderException("AWS_MIXED_CURRENCIES", "AWS returned multiple cost units in one response; values were not combined.", HttpStatus.BAD_GATEWAY);
        }
        return returned.toUpperCase(Locale.ROOT);
    }

    private BillingProviderException mapServiceError(AwsServiceException ex) {
        AwsErrorDetails details = ex.awsErrorDetails();
        String code = details == null ? "" : details.errorCode();
        String upper = code == null ? "" : code.toUpperCase(Locale.ROOT);
        if (upper.contains("ACCESSDENIED") || upper.contains("UNAUTHORIZED")) {
            status.set(new ProviderStatus("AWS_ACCESS_DENIED", "AWS denied Cost Explorer access. Grant ce:GetCostAndUsage to the configured identity."));
            return new BillingProviderException("AWS_ACCESS_DENIED", status.get().message(), HttpStatus.FORBIDDEN);
        }
        if (upper.contains("EXPIREDTOKEN") || upper.contains("INVALIDCLIENTTOKEN") || upper.contains("UNRECOGNIZEDCLIENT") ||
            upper.contains("SIGNATURE") || upper.contains("AUTHFAILURE")) {
            status.set(new ProviderStatus("AWS_AUTHENTICATION_REQUIRED", "AWS credentials were rejected or expired. Refresh the configured credential source."));
            return new BillingProviderException("AWS_AUTHENTICATION_REQUIRED", status.get().message(), HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (upper.contains("VALIDATION") || upper.contains("INVALIDNEXTTOKEN") || upper.contains("REQUESTCHANGED")) {
            status.set(new ProviderStatus("AWS_REQUEST_INVALID", "AWS Cost Explorer rejected the requested date range or query."));
            return new BillingProviderException("AWS_REQUEST_INVALID", status.get().message(), HttpStatus.BAD_REQUEST);
        }
        if (upper.contains("THROTTL") || upper.contains("LIMITEXCEEDED")) {
            status.set(new ProviderStatus("AWS_UNAVAILABLE", "AWS Cost Explorer is throttling requests. Wait briefly and retry."));
            return new BillingProviderException("AWS_THROTTLED", status.get().message(), HttpStatus.SERVICE_UNAVAILABLE);
        }
        status.set(new ProviderStatus("AWS_UNAVAILABLE", "AWS Cost Explorer is unavailable. Retry later."));
        log.warn("AWS Cost Explorer returned a service error (HTTP {}).", ex.statusCode());
        return new BillingProviderException("AWS_UNAVAILABLE", status.get().message(), HttpStatus.SERVICE_UNAVAILABLE);
    }

    @PreDestroy
    public void close() {
        client.close();
        if (credentialsProvider instanceof software.amazon.awssdk.utils.SdkAutoCloseable closeable) {
            try { closeable.close(); } catch (Exception ignored) { log.debug("AWS credentials provider close failed."); }
        }
    }
}
