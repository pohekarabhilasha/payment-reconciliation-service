package com.abhilasha.reconciliation.alert;

import java.math.BigDecimal;

// Raised inside the app when anomaly detection flags a payment
public record PaymentFlaggedEvent(String paymentReference, String accountId, BigDecimal amount, String reason) {
}
