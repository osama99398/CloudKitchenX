package org.dev.cloudkitchenx.identity.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.SnsClientBuilder;

@Configuration
@ConditionalOnProperty(prefix = "cloudkitchenx.messaging.aws", name = "enabled", havingValue = "true")
public class AwsMessagingConfiguration {

    @Bean(destroyMethod = "close")
    public SnsClient snsClient(AwsMessagingProperties awsMessagingProperties) {
        SnsClientBuilder builder = SnsClient.builder()
                .region(Region.of(awsMessagingProperties.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
                        awsMessagingProperties.getAccessKey(),
                        awsMessagingProperties.getSecretKey()
                )));

        if (awsMessagingProperties.getEndpoint() != null) {
            builder.endpointOverride(awsMessagingProperties.getEndpoint());
        }

        return builder.build();
    }
}

