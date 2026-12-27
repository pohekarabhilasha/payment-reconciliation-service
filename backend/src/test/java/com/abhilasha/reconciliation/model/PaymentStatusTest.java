package com.abhilasha.reconciliation.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentStatusTest {

    @Test
    void payment_shouldMoveThroughItsLifecycle() {
        Transaction t = new Transaction();
        t.moveTo(PaymentStatus.AUTHORIZED);
        t.moveTo(PaymentStatus.SETTLED);
        t.moveTo(PaymentStatus.RECONCILED);

        assertEquals(PaymentStatus.RECONCILED, t.getPaymentStatus());
    }

    @Test
    void payment_shouldNotSkipSettlement() {
        Transaction t = new Transaction();
        t.moveTo(PaymentStatus.AUTHORIZED);

        assertThrows(IllegalStateException.class, () -> t.moveTo(PaymentStatus.RECONCILED));
        assertEquals(PaymentStatus.AUTHORIZED, t.getPaymentStatus());
    }
}
