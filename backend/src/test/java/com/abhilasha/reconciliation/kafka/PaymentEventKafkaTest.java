package com.abhilasha.reconciliation.kafka;

import com.abhilasha.reconciliation.model.PaymentStatus;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.repository.DeadLetterEventRepository;
import com.abhilasha.reconciliation.repository.ProcessedEventRepository;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Runs against a real Kafka and a real PostgreSQL in Docker, started by Testcontainers
@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=true",
        "jwt.secret=test-only-secret-that-is-long-enough-123"
})
class PaymentEventKafkaTest {

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.0.0");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private TransactionRepository transactions;

    @Autowired
    private ProcessedEventRepository processedEvents;

    @Autowired
    private DeadLetterEventRepository deadLetters;

    @BeforeEach
    void clean() {
        deadLetters.deleteAll();
        processedEvents.deleteAll();
        transactions.deleteAll();
    }

    private String event(String eventId, String reference, String accountId, String amount) {
        return """
                {"eventId":"%s","paymentReference":"%s","accountId":"%s",
                 "amount":%s,"currency":"EUR","occurredAt":"2026-12-27T10:00:00Z"}
                """.formatted(eventId, reference, accountId, amount);
    }

    @Test
    void paymentEvent_isSavedAsAuthorized() {
        String ref = "PAY-" + UUID.randomUUID();
        kafkaTemplate.send(KafkaTopics.PAYMENT_AUTHORIZED, "ACC-1", event(UUID.randomUUID().toString(), ref, "ACC-1", "50.00"));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<Transaction> saved = transactions.findAll();
            assertEquals(1, saved.size());
            assertEquals(ref, saved.get(0).getReference());
            assertEquals("ACC-1", saved.get(0).getAccountId());
            assertEquals(PaymentStatus.AUTHORIZED, saved.get(0).getPaymentStatus());
        });
    }

    @Test
    void sameEventTwice_isSavedOnce() {
        String eventId = UUID.randomUUID().toString();
        String message = event(eventId, "PAY-" + UUID.randomUUID(), "ACC-2", "75.00");
        kafkaTemplate.send(KafkaTopics.PAYMENT_AUTHORIZED, "ACC-2", message);
        kafkaTemplate.send(KafkaTopics.PAYMENT_AUTHORIZED, "ACC-2", message);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertEquals(1, processedEvents.count()));
        // Give the second copy time to arrive, then check it was skipped
        await().pollDelay(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertEquals(1, transactions.count()));
    }

    @Test
    void veryLargePayment_isSavedAndFlagged() {
        kafkaTemplate.send(KafkaTopics.PAYMENT_AUTHORIZED, "ACC-4",
                event(UUID.randomUUID().toString(), "PAY-" + UUID.randomUUID(), "ACC-4", "25000.00"));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            List<Transaction> flagged = transactions.findByFlaggedTrue();
            assertEquals(1, flagged.size());
            assertEquals("ACC-4", flagged.get(0).getAccountId());
        });
    }

    @Test
    void badMessage_goesToDeadLetterTopic() {
        kafkaTemplate.send(KafkaTopics.PAYMENT_AUTHORIZED, "ACC-3", "this is not json");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertEquals(1, deadLetters.count());
            assertEquals("ACC-3", deadLetters.findAll().get(0).getMessageKey());
        });
        assertEquals(0, transactions.count());
    }
}
