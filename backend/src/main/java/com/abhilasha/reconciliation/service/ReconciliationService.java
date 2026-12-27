package com.abhilasha.reconciliation.service;

import com.abhilasha.reconciliation.model.PaymentStatus;
import com.abhilasha.reconciliation.dto.ReconciliationSummary;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.model.TransactionStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReconciliationService {

    private final TransactionRepository repository;

    public ReconciliationService(TransactionRepository repository) {
        this.repository = repository;
    }

    // One database transaction: either every status is saved or none are
    @Transactional
    public ReconciliationSummary reconcile() {
        List<Transaction> internalList = repository.findBySource(TransactionSource.INTERNAL);
        List<Transaction> bankList = repository.findBySource(TransactionSource.BANK);

        // Index bank rows by reference, so each lookup is O(1)
        // instead of looping through the whole bank list every time
        Map<String, Transaction> bankByReference = new HashMap<>();
        for (Transaction bank : bankList) {
            bankByReference.put(bank.getReference(), bank);
        }

        int matched = 0;
        int discrepancies = 0;

        for (Transaction internal : internalList) {
            Transaction bank = bankByReference.get(internal.getReference());
            if (bank == null) {
                continue; // not on the bank statement, stays UNMATCHED and AUTHORIZED
            }

            // compareTo, not equals: 100.0 and 100.00 are the same money
            boolean sameAmount = internal.getAmount().compareTo(bank.getAmount()) == 0;
            TransactionStatus result = sameAmount
                    ? TransactionStatus.MATCHED
                    : TransactionStatus.DISCREPANCY;
            internal.setStatus(result);
            bank.setStatus(result);
            updatePaymentStatus(internal, sameAmount);

            if (sameAmount) {
                matched++;
            } else {
                discrepancies++;
            }
        }

        repository.saveAll(internalList);
        repository.saveAll(bankList);

        // Count how many are still unmatched (on both sides)
        int unmatched = repository.findByStatus(TransactionStatus.UNMATCHED).size();

        return new ReconciliationSummary(matched, discrepancies, unmatched);
    }

    private void updatePaymentStatus(Transaction payment, boolean sameAmount) {
        // Rows saved before this column existed have no status yet
        if (payment.getPaymentStatus() == null) {
            payment.moveTo(PaymentStatus.AUTHORIZED);
        }
        // Being on the bank statement means the payment has settled
        if (payment.getPaymentStatus() == PaymentStatus.AUTHORIZED) {
            payment.moveTo(PaymentStatus.SETTLED);
        }
        PaymentStatus target = sameAmount ? PaymentStatus.RECONCILED : PaymentStatus.EXCEPTION;
        // Skip if already there, so running reconciliation twice is safe
        if (payment.getPaymentStatus() != target) {
            payment.moveTo(target);
        }
    }
}
