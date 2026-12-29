package com.abhilasha.reconciliation.repository;

import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.model.TransactionStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    // Find all transactions from one source (INTERNAL or BANK)
    List<Transaction> findBySource(TransactionSource source);

    // Find all transactions with a given status (UNMATCHED, MATCHED, etc.)
    List<Transaction> findByStatus(TransactionStatus status);

    // One page of a status, for the list endpoints
    Page<Transaction> findByStatus(TransactionStatus status, Pageable pageable);

    // Runs SELECT COUNT(*) in the database instead of loading every row into memory
    long countByStatus(TransactionStatus status);

    // Used by the Kafka consumer, so a payment already uploaded by CSV is not saved twice
    boolean existsBySourceAndReference(TransactionSource source, String reference);

    // Used by anomaly detection
    long countByAccountIdAndSource(String accountId, TransactionSource source);

    long countByAccountIdAndReceivedAtAfter(String accountId, Instant after);

    @Query("select avg(t.amount) from Transaction t where t.accountId = :accountId and t.source = :source")
    Double averageAmount(@Param("accountId") String accountId, @Param("source") TransactionSource source);

    List<Transaction> findByFlaggedTrue();

    Page<Transaction> findByFlaggedTrue(Pageable pageable);
}
