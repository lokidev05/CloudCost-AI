package com.cloudcost.cloud;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.costexplorer.CostExplorerClient;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.core.retry.RetryMode;

import java.time.Duration;

/** AWS-only beans are not created in demo mode. Building the client does not issue an AWS request. */
@Configuration
@ConditionalOnProperty(prefix = "cloudcost.billing", name = "provider", havingValue = "aws")
public class AwsBillingConfiguration {
    @Bean
    AwsCredentialsProvider awsCredentialsProvider(@Value("${cloudcost.aws.profile:}") String profile) {
        if (profile != null && !profile.isBlank()) {
            return ProfileCredentialsProvider.builder().profileName(profile.trim()).build();
        }
        return DefaultCredentialsProvider.create();
    }

    @Bean
    CostExplorerClient costExplorerClient(AwsCredentialsProvider credentialsProvider,
                                          @Value("${cloudcost.aws.region:us-east-1}") String region) {
        return CostExplorerClient.builder()
            .region(Region.of(region))
            .credentialsProvider(credentialsProvider)
            // AWS SDK standard retry strategy is bounded; these caps apply to an attempt and whole API call.
            .overrideConfiguration(ClientOverrideConfiguration.builder()
                .apiCallAttemptTimeout(Duration.ofSeconds(8))
                .apiCallTimeout(Duration.ofSeconds(25))
                .retryStrategy(RetryMode.STANDARD).build())
            .httpClientBuilder(UrlConnectionHttpClient.builder()
                .connectionTimeout(Duration.ofSeconds(3)).socketTimeout(Duration.ofSeconds(10)))
            .build();
    }

    @Bean
    AwsCostExplorerProvider awsCostExplorerProvider(CostExplorerClient client, AwsCredentialsProvider credentialsProvider,
                                                     @Value("${cloudcost.aws.billing-view-arn:}") String billingViewArn) {
        return new AwsCostExplorerProvider(client, credentialsProvider, billingViewArn);
    }
}
