package com.abhilasha.reconciliation.service;

import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// Rule-based anomaly detection. No machine learning: three simple rules
// that a person can read and explain. The limits come from configuration.
@Service
public class AnomalyDetector {

    private final TransactionRepository repository;
    private final BigDecimal largeAmount;
    private final BigDecimal averageMultiplier;
    private final long minHistory;
    private final long maxPerMinute;

    public AnomalyDetector(TransactionRepository repository,
                           @Value("${app.anomaly.large-amount:10000}") BigDecimal largeAmount,
                           @Value("${app.anomaly.average-multiplier:3}") BigDecimal averageMultiplier,
                           @Value("${app.anomaly.min-history:3}") long minHistory,
                           @Value("${app.anomaly.max-per-minute:5}") long maxPerMinute) {
        this.repository = repository;
        this.largeAmount = largeAmount;
        this.averageMultiplier = averageMultiplier;
        this.minHistory = minHistory;
        this.maxPerMinute = maxPerMinute;
    }

    // Checked before the new payment is saved, so the history doesn't include it.
    // Returns the reasons it looks unusual, or an empty list if it looks normal.
    public List<String> check(String accountId, BigDecimal amount) {
        List<String> reasons = new ArrayList<>();

        // Rule 1: a very large payment
        if (amount.compareTo(largeAmount) >= 0) {
            reasons.add("Amount is at or above the large payment limit of " + largeAmount);
        }

        // Rule 2: much bigger than this account usually pays.
        // Only once there is enough history, otherwise every new account looks unusual.
        if (repository.countByAccountIdAndSource(accountId, TransactionSource.INTERNAL) >= minHistory) {
            Double average = repository.averageAmount(accountId, TransactionSource.INTERNAL);
            if (average != null && amount.compareTo(BigDecimal.valueOf(average).multiply(averageMultiplier)) > 0) {
                reasons.add("Amount is more than " + averageMultiplier + "x this account's average");
            }
        }

        // Rule 3: too many payments from one account in a short time
        Instant oneMinuteAgo = Instant.now().minus(Duration.ofMinutes(1));
        if (repository.countByAccountIdAndReceivedAtAfter(accountId, oneMinuteAgo) >= maxPerMinute) {
            reasons.add("More than " + maxPerMinute + " payments from this account in one minute");
        }

        return reasons;
    }
}
