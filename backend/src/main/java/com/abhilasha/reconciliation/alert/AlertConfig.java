package com.abhilasha.reconciliation.alert;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.sns.SnsClient;

// Only switched on when APP_ALERTS_SNS_TOPIC_ARN is set, which Terraform does on AWS.
// Locally and on Render there is no SNS, so flagged payments are only logged.
@Configuration
@ConditionalOnProperty(name = "app.alerts.sns-topic-arn")
public class AlertConfig {

    // Region and credentials come from the ECS task's IAM role
    @Bean
    public SnsClient snsClient() {
        return SnsClient.create();
    }

    @Bean
    public SnsAlertListener snsAlertListener(SnsClient snsClient,
                                             @Value("${app.alerts.sns-topic-arn}") String topicArn) {
        return new SnsAlertListener(snsClient, topicArn);
    }
}
