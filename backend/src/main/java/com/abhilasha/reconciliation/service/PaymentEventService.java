package com.abhilasha.reconciliation.service;

import com.abhilasha.reconciliation.alert.PaymentFlaggedEvent;
import com.abhilasha.reconciliation.kafka.InvalidPaymentEventException;
import com.abhilasha.reconciliation.kafka.PaymentEvent;
import com.abhilasha.reconciliation.model.PaymentStatus;
import com.abhilasha.reconciliation.model.ProcessedEvent;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.model.TransactionStatus;
import com.abhilasha.reconciliation.repository.ProcessedEventRepository;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.ApplicationEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class PaymentEventService {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventService.class);

    private final TransactionRepository transactions;
    private final ProcessedEventRepository processedEvents;
    private final JsonMapper jsonMapper;
    private final AnomalyDetector anomalyDetector;
    private final ApplicationEventPublisher events;

    // Counters for Prometheus. They show up as payments_received_total and so on.
    private final Counter received;
    private final Counter duplicates;
    private final Counter flagged;

    public PaymentEventService(TransactionRepository transactions,
                               ProcessedEventRepository processedEvents,
                               JsonMapper jsonMapper,
                               AnomalyDetector anomalyDetector,
                               ApplicationEventPublisher events,
                               MeterRegistry meterRegistry) {
        this.transactions = transactions;
        this.processedEvents = processedEvents;
        this.jsonMapper = jsonMapper;
        this.anomalyDetector = anomalyDetector;
        this.events = events;
        this.received = Counter.builder("payments.received").description("Payment events saved from Kafka").register(meterRegistry);
        this.duplicates = Counter.builder("payments.duplicates").description("Repeated payment events skipped").register(meterRegistry);
        this.flagged = Counter.builder("payments.flagged").description("Payments flagged by anomaly detection").register(meterRegistry);
    }

    // Idempotent consumer: Kafka can deliver the same message more than once,
    // so we remember each eventId and skip it the second time.
    // Returns true if a new payment was saved.
    @Transactional
    public boolean process(String message) {
        PaymentEvent event = parse(message);

        if (processedEvents.existsById(event.eventId())) {
            log.info("Skipping duplicate event {}", event.eventId());
            duplicates.increment();
            return false;
        }

        boolean saved = false;
        if (transactions.existsBySourceAndReference(TransactionSource.INTERNAL, event.paymentReference())) {
            // Same payment already uploaded by CSV: nothing new to save
            log.info("Payment {} already exists, not saving it again", event.paymentReference());
        } else {
            Transaction payment = toTransaction(event);
            List<String> reasons = anomalyDetector.check(event.accountId(), event.amount());
            if (!reasons.isEmpty()) {
                payment.flag(String.join("; ", reasons));
                flagged.increment();
                log.warn("Payment {} flagged: {}", event.paymentReference(), payment.getFlagReason());
                // Handled after the transaction commits, see SnsAlertListener
                events.publishEvent(new PaymentFlaggedEvent(event.paymentReference(), event.accountId(),
                        event.amount(), payment.getFlagReason()));
            }
            transactions.save(payment);
            received.increment();
            saved = true;
        }

        // Saved in the same transaction as the payment
        processedEvents.save(new ProcessedEvent(event.eventId()));
        return saved;
    }

    private PaymentEvent parse(String message) {
        PaymentEvent event;
        try {
            event = jsonMapper.readValue(message, PaymentEvent.class);
        } catch (JacksonException e) {
            throw new InvalidPaymentEventException("Message is not valid JSON", e);
        }
        if (event == null || isBlank(event.eventId()) || isBlank(event.paymentReference())
                || isBlank(event.accountId()) || event.occurredAt() == null) {
            throw new InvalidPaymentEventException("Message is missing a required field");
        }
        if (event.amount() == null || event.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidPaymentEventException("Amount must be greater than zero");
        }
        return event;
    }

    private Transaction toTransaction(PaymentEvent event) {
        Transaction t = new Transaction();
        t.setSource(TransactionSource.INTERNAL);
        t.setReference(event.paymentReference());
        t.setAmount(event.amount());
        t.setTransactionDate(event.occurredAt().atZone(ZoneOffset.UTC).toLocalDate());
        t.setDescription("Received from Kafka");
        t.setAccountId(event.accountId());
        t.setReceivedAt(Instant.now());
        t.setStatus(TransactionStatus.UNMATCHED);
        t.moveTo(PaymentStatus.AUTHORIZED);
        return t;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
