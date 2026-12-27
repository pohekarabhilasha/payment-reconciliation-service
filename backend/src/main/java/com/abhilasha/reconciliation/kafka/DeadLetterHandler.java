package com.abhilasha.reconciliation.kafka;

import com.abhilasha.reconciliation.model.DeadLetterEvent;
import com.abhilasha.reconciliation.repository.DeadLetterEventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

// Called for every message that lands on the dead-letter topic.
// It saves the message and the reason, so someone can look at it and fix or replay it.
@Component("deadLetterHandler")
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class DeadLetterHandler {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterHandler.class);

    private final DeadLetterEventRepository repository;
    private final Counter deadLetters;

    public DeadLetterHandler(DeadLetterEventRepository repository, MeterRegistry meterRegistry) {
        this.repository = repository;
        this.deadLetters = Counter.builder("payments.dead.letter")
                .description("Payment messages sent to the dead-letter topic").register(meterRegistry);
    }

    public void handle(ConsumerRecord<String, String> record) {
        String reason = header(record, KafkaHeaders.DLT_EXCEPTION_MESSAGE);
        log.warn("Payment message sent to dead-letter topic. key={}, reason={}", record.key(), reason);
        repository.save(new DeadLetterEvent(record.topic(), record.key(), record.value(), reason));
        deadLetters.increment();
    }

    private String header(ConsumerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
