package com.abhilasha.ingestion.payment;

import java.math.BigDecimal;
import java.time.Instant;

// The Kafka message. Same fields as the PaymentEvent the reconciliation service reads.
public record PaymentEvent(
        String eventId,
        String paymentReference,
        String accountId,
        BigDecimal amount,
        String currency,
        Instant occurredAt
) {

    public static PaymentEvent from(PaymentRecord record) {
        return new PaymentEvent(record.eventId(), record.paymentReference(), record.accountId(),
                record.amount(), record.currency(), record.createdAt());
    }
}
