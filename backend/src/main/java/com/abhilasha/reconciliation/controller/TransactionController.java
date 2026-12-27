package com.abhilasha.reconciliation.controller;

import com.abhilasha.reconciliation.dto.ImportResult;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import com.abhilasha.reconciliation.service.TransactionService;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.model.TransactionStatus;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/transactions")
@CrossOrigin
public class TransactionController {

    private final TransactionService service;
    private final TransactionRepository repository;

    public TransactionController(TransactionService service, TransactionRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    // Upload a CSV file. Pass the source as a URL parameter: INTERNAL or BANK
    @PostMapping("/import")
    public ResponseEntity<String> importCsv(@RequestParam("file") MultipartFile file,
                            @RequestParam("source") TransactionSource source) {
        try {
            ImportResult result = service.importCsv(file, source);
            return ResponseEntity.ok("Imported " + result.imported() + " transactions from " + source
                    + ", skipped " + result.skipped() + " duplicates");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error importing file: " + e.getMessage());
        }
    }

    // Get all transactions (to check what's in the database)
    @GetMapping
    public List<Transaction> getAll() {
        return repository.findAll();
    }

    // Get all matched transactions
    @GetMapping("/matched")
    public List<Transaction> getMatched() {
        return repository.findByStatus(TransactionStatus.MATCHED);
    }

    // Get all unmatched transactions (missing on one side)
    @GetMapping("/unmatched")
    public List<Transaction> getUnmatched() {
        return repository.findByStatus(TransactionStatus.UNMATCHED);
    }

    // Get all discrepancies (reference matches but amount differs)
    @GetMapping("/discrepancies")
    public List<Transaction> getDiscrepancies() {
        return repository.findByStatus(TransactionStatus.DISCREPANCY);
    }

    // Payments flagged by anomaly detection, for someone to review
    @GetMapping("/flagged")
    public List<Transaction> getFlagged() {
        return repository.findByFlaggedTrue();
    }

    // Delete all transactions (for a fresh reconciliation run)
    @DeleteMapping("/clear")
    public String clearAll() {
        repository.deleteAll();
        return "All transactions cleared";
    }
}
