package com.abhilasha.reconciliation.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
        name = "transactions",
        // The same reference can only exist once per source
        uniqueConstraints = @UniqueConstraint(
                name = "uk_transactions_source_reference",
                columnNames = {"source", "reference"})
)
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionSource source;

    @Column(nullable = false)
    private String reference;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDate transactionDate;

    private String description;

    // Set for payments that arrive through Kafka. CSV rows don't have one.
    private String accountId;

    // When the payment arrived through Kafka, used by the "too many in one minute" rule
    private Instant receivedAt;

    // Set by anomaly detection. Boolean, not boolean, so older rows can be empty.
    private Boolean flagged;

    @Column(length = 500)
    private String flagReason;

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public boolean isFlagged() {
        return Boolean.TRUE.equals(flagged);
    }

    public String getFlagReason() {
        return flagReason;
    }

    // Flagging doesn't block the payment. It marks it for someone to review.
    public void flag(String reason) {
        this.flagged = true;
        this.flagReason = reason;
    }

    public String getAccountId() {
        return accountId;
    }

    public void setAccountId(String accountId) {
        this.accountId = accountId;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public TransactionSource getSource() {
        return source;
    }

    public void setSource(TransactionSource source) {
        this.source = source;
    }

    public String getReference() {
        return reference;
    }

    public void setReference(String reference) {
        this.reference = reference;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public LocalDate getTransactionDate() {
        return transactionDate;
    }

    public void setTransactionDate(LocalDate transactionDate) {
        this.transactionDate = transactionDate;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public void setStatus(TransactionStatus status) {
        this.status = status;
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionStatus status = TransactionStatus.UNMATCHED;

    // Only set for INTERNAL rows. Bank rows are evidence, not payments, so they stay null.
    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus;

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    // There is no plain setter, so a payment can never skip a step
    public void moveTo(PaymentStatus next) {
        // A payment always starts as AUTHORIZED
        boolean allowed = paymentStatus == null
                ? next == PaymentStatus.AUTHORIZED
                : paymentStatus.canMoveTo(next);
        if (!allowed) {
            throw new IllegalStateException(
                    "Payment " + reference + " cannot move from " + paymentStatus + " to " + next);
        }
        paymentStatus = next;
    }
}
