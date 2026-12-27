package com.abhilasha.reconciliation.kafka;

import java.math.BigDecimal;
import java.time.Instant;

// The message App 1 sends when a payment is authorized.
// eventId is unique per message, so a repeated message can be spotted and skipped.
public record PaymentEvent(
        String eventId,
        String paymentReference,
        String accountId,
        BigDecimal amount,
        String currency,
        Instant occurredAt
) {
}
