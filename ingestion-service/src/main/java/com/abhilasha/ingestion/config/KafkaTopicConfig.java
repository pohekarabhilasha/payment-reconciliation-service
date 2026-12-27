package com.abhilasha.ingestion.config;

import com.abhilasha.ingestion.payment.PaymentPublisher;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    // Same topic the reconciliation service reads. Creating it here too is safe:
    // Kafka does nothing if it already exists.
    @Bean
    public NewTopic paymentAuthorizedTopic() {
        return TopicBuilder.name(PaymentPublisher.TOPIC).partitions(3).replicas(1).build();
    }
}
