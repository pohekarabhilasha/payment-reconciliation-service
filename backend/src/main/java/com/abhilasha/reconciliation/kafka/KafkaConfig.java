package com.abhilasha.reconciliation.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaRetryTopic;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.retrytopic.RetryTopicConfiguration;
import org.springframework.kafka.retrytopic.RetryTopicConfigurationBuilder;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

// Only switched on when app.kafka.enabled=true, so the app still runs where there is no Kafka (Render).
@Configuration
@EnableKafkaRetryTopic
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class KafkaConfig {

    // 3 partitions: up to 3 consumers in the group can read in parallel.
    // Messages with the same key (accountId) always go to the same partition, so they stay in order.
    @Bean
    public NewTopic paymentAuthorizedTopic() {
        return TopicBuilder.name(KafkaTopics.PAYMENT_AUTHORIZED)
                .partitions(3)
                .replicas(1)
                .build();
    }

    // Retry topics use this to wait between attempts without holding a consumer thread
    @Bean
    public TaskScheduler retryTopicTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("kafka-retry-");
        return scheduler;
    }

    // Non-blocking retries: a failed message moves to a retry topic and waits there,
    // so it does not hold up the messages behind it. After 4 attempts in total it goes
    // to the dead-letter topic (payment-authorized-dlt).
    // Trade-off: while one message waits on a retry topic, later messages for the same
    // account can be processed first, so strict ordering is lost for that message.
    @Bean
    public RetryTopicConfiguration paymentRetryTopics(KafkaTemplate<String, String> kafkaTemplate) {
        return RetryTopicConfigurationBuilder.newInstance()
                .maxAttempts(4)
                .exponentialBackoff(1000, 2.0, 10000)
                .notRetryOn(InvalidPaymentEventException.class)
                .includeTopic(KafkaTopics.PAYMENT_AUTHORIZED)
                .dltHandlerMethod("deadLetterHandler", "handle")
                .create(kafkaTemplate);
    }
}
