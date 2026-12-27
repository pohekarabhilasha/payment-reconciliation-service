package com.abhilasha.ingestion.payment;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

@Component
public class PaymentPublisher {

    public static final String TOPIC = "payment-authorized";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final Counter publishFailures;

    public PaymentPublisher(KafkaTemplate<String, String> kafkaTemplate, JsonMapper jsonMapper, MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
        this.publishFailures = Counter.builder("payments.publish.failures")
                .description("Payments that could not be sent to Kafka").register(meterRegistry);
    }

    // Key = accountId, so all payments for one account go to the same partition and stay in order.
    public Mono<Void> publish(PaymentRecord record) {
        String message = jsonMapper.writeValueAsString(PaymentEvent.from(record));
        return Mono.fromFuture(() -> kafkaTemplate.send(TOPIC, record.accountId(), message))
                // send() can block for a short time while it fetches topic details,
                // so it runs on a thread pool meant for that, never on the event loop
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(Duration.ofSeconds(10))
                .doOnError(e -> publishFailures.increment())
                .then();
    }
}
