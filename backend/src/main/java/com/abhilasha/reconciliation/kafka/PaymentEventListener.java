package com.abhilasha.reconciliation.kafka;

import com.abhilasha.reconciliation.service.PaymentEventService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class PaymentEventListener {

    private final PaymentEventService service;

    public PaymentEventListener(PaymentEventService service) {
        this.service = service;
    }

    // All instances share the group "reconciliation-service", so Kafka gives each
    // partition to only one consumer. The offset is committed after this method
    // returns, so a crash halfway means the message is read again (at-least-once).
    @KafkaListener(topics = KafkaTopics.PAYMENT_AUTHORIZED, groupId = "reconciliation-service")
    public void onMessage(String message) {
        service.process(message);
    }
}
