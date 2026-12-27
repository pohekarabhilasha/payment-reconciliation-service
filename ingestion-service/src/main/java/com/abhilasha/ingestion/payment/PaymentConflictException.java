package com.abhilasha.ingestion.payment;

// The same Idempotency-Key was reused for a different payment
public class PaymentConflictException extends RuntimeException {

    public PaymentConflictException(String message) {
        super(message);
    }
}
