package com.abhilasha.ingestion.payment;

import java.math.BigDecimal;

public record PaymentResponse(
        String paymentId,
        String paymentReference,
        String accountId,
        BigDecimal amount,
        String currency,
        String status
) {

    public static PaymentResponse from(PaymentRecord record) {
        return new PaymentResponse(record.paymentId(), record.paymentReference(), record.accountId(),
                record.amount(), record.currency(), record.status());
    }
}
