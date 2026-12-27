package com.abhilasha.ingestion.payment;

// created = true for a new payment, false when the same Idempotency-Key was sent again
public record PaymentResult(PaymentRecord record, boolean created) {
}
