package com.abhilasha.reconciliation.model;

// Where a payment is in its life. Different from TransactionStatus,
// which only says how the last matching run went for a row.
public enum PaymentStatus {
    AUTHORIZED,   // we recorded the payment, the bank has not confirmed it yet
    SETTLED,      // the bank statement shows the payment
    RECONCILED,   // our record and the bank agree on the amount
    EXCEPTION,    // the amounts differ, someone needs to look at it
    FAILED;       // the payment did not go through

    // Only these moves are allowed. Anything else is a bug in the calling code.
    public boolean canMoveTo(PaymentStatus next) {
        return switch (this) {
            case AUTHORIZED -> next == SETTLED || next == FAILED;
            case SETTLED -> next == RECONCILED || next == EXCEPTION;
            case EXCEPTION -> next == RECONCILED;   // fixed after investigation
            case RECONCILED, FAILED -> false;       // final states
        };
    }
}
