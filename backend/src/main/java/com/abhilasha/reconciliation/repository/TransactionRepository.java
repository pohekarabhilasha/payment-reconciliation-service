package com.abhilasha.reconciliation.repository;

import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.model.TransactionStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    // Find all transactions from one source (INTERNAL or BANK)
    List<Transaction> findBySource(TransactionSource source);

    // Find all transactions with a given status (UNMATCHED, MATCHED, etc.)
    List<Transaction> findByStatus(TransactionStatus status);

    // Used by the Kafka consumer, so a payment already uploaded by CSV is not saved twice
    boolean existsBySourceAndReference(TransactionSource source, String reference);
}
