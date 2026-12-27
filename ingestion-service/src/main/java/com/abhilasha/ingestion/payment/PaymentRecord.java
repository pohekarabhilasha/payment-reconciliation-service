package com.abhilasha.ingestion.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

// One payment as stored in DynamoDB, keyed by the client's Idempotency-Key.
// "published" says whether the Kafka message has been sent yet.
public record PaymentRecord(
        String idempotencyKey,
        String paymentId,
        String eventId,
        String paymentReference,
        String accountId,
        BigDecimal amount,
        String currency,
        String status,
        boolean published,
        Instant createdAt
) {

    public static PaymentRecord newAuthorized(String idempotencyKey, PaymentRequest request) {
        return new PaymentRecord(
                idempotencyKey,
                UUID.randomUUID().toString(),
                // eventId stays the same if we publish again, so App 2 can skip the repeat
                UUID.randomUUID().toString(),
                request.paymentReference(),
                request.accountId(),
                request.amount(),
                request.currency(),
                "AUTHORIZED",
                false,
                Instant.now());
    }

    // Same key must mean the same payment. compareTo, because 50.0 and 50.00 are the same money.
    public boolean matches(PaymentRequest request) {
        return paymentReference.equals(request.paymentReference())
                && accountId.equals(request.accountId())
                && amount.compareTo(request.amount()) == 0
                && currency.equals(request.currency());
    }

    public PaymentRecord asPublished() {
        return new PaymentRecord(idempotencyKey, paymentId, eventId, paymentReference, accountId,
                amount, currency, status, true, createdAt);
    }
}
