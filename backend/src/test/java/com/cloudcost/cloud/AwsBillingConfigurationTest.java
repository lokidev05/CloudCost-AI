package com.cloudcost.cloud;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.costexplorer.CostExplorerClient;
import software.amazon.awssdk.utils.SdkAutoCloseable;

import static org.junit.jupiter.api.Assertions.*;

class AwsBillingConfigurationTest {
    private final AwsBillingConfiguration configuration = new AwsBillingConfiguration();

    @Test void awsClientUsesConfiguredCostExplorerRegionWithoutMakingCalls() {
        var credentials = configuration.awsCredentialsProvider("");
        assertInstanceOf(DefaultCredentialsProvider.class, credentials);
        CostExplorerClient client = configuration.costExplorerClient(credentials, "us-east-1");
        try {
            assertEquals(Region.US_EAST_1, client.serviceClientConfiguration().region());
        } finally {
            client.close();
            if (credentials instanceof SdkAutoCloseable closeable) closeable.close();
        }
    }

    @Test void explicitProfileIsUsedOnlyWhenConfigured() {
        var credentials = configuration.awsCredentialsProvider("phase5-test-profile");
        try { assertInstanceOf(ProfileCredentialsProvider.class, credentials); }
        finally { if (credentials instanceof SdkAutoCloseable closeable) closeable.close(); }
    }

    @Test void awsModeCanStartWithoutCredentialsAndDoesNotClaimAConnection() {
        new ApplicationContextRunner().withUserConfiguration(AwsBillingConfiguration.class)
            .withPropertyValues("cloudcost.billing.provider=aws", "cloudcost.aws.profile=")
            .run(context -> {
                assertNull(context.getStartupFailure());
                assertNotNull(context.getBean(CostExplorerClient.class));
                assertEquals("AWS_AUTHENTICATION_REQUIRED", context.getBean(AwsCostExplorerProvider.class).status().code());
            });
    }
}
