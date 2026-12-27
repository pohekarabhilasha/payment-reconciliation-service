package com.abhilasha.reconciliation.service;

import com.abhilasha.reconciliation.dto.ImportResult;
import com.abhilasha.reconciliation.model.PaymentStatus;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.model.TransactionStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class TransactionService {

    private final TransactionRepository repository;

    public TransactionService(TransactionRepository repository) {
        this.repository = repository;
    }

    // Reads a CSV file and saves each new row as a Transaction.
    // Idempotent: a reference already saved for this source is skipped,
    // so uploading the same file twice does not create duplicates.
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importCsv(MultipartFile file, TransactionSource source) throws IOException {
        Set<String> seen = new HashSet<>();
        for (Transaction existing : repository.findBySource(source)) {
            seen.add(existing.getReference());
        }

        List<Transaction> newRows = new ArrayList<>();
        int skipped = 0;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            reader.readLine(); // skip the header row

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                Transaction t = parseRow(line, source);
                // add() returns false when the reference is already in the set
                if (seen.add(t.getReference())) {
                    newRows.add(t);
                } else {
                    skipped++;
                }
            }
        }

        repository.saveAll(newRows);
        return new ImportResult(newRows.size(), skipped);
    }

    private Transaction parseRow(String line, TransactionSource source) {
        // Limit of 4 keeps any commas inside the description
        String[] parts = line.split(",", 4);
        if (parts.length < 3) {
            throw new IllegalArgumentException("Invalid row: " + line);
        }

        Transaction t = new Transaction();
        t.setSource(source);
        t.setReference(parts[0].trim());
        t.setAmount(new BigDecimal(parts[1].trim()));
        t.setTransactionDate(LocalDate.parse(parts[2].trim()));
        t.setDescription(parts.length == 4 ? parts[3].trim() : null);
        t.setStatus(TransactionStatus.UNMATCHED);
        if (source == TransactionSource.INTERNAL) {
            t.moveTo(PaymentStatus.AUTHORIZED);
        }
        return t;
    }
}
