package com.abhilasha.reconciliation.kafka;

// Thrown when a message can never succeed, such as broken JSON or a missing amount.
// Retrying would not help, so these go straight to the dead-letter topic.
public class InvalidPaymentEventException extends RuntimeException {

    public InvalidPaymentEventException(String message) {
        super(message);
    }

    public InvalidPaymentEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
