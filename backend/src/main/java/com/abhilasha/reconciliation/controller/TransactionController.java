package com.abhilasha.reconciliation.controller;

import com.abhilasha.reconciliation.dto.ImportResult;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import com.abhilasha.reconciliation.service.TransactionService;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.model.TransactionStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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

    // Paging: ?page=0&size=100. The response body stays a plain JSON list, so the
    // dashboard keeps working, and the X-Total-Count header says how many rows exist.
    // size is capped, so one request can never pull a whole huge table.
    static final int DEFAULT_PAGE_SIZE = 500;
    static final int MAX_PAGE_SIZE = 1000;

    @GetMapping
    public ResponseEntity<List<Transaction>> getAll(@RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        return asPage(repository.findAll(pageable(page, size)));
    }

    @GetMapping("/matched")
    public ResponseEntity<List<Transaction>> getMatched(@RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        return asPage(repository.findByStatus(TransactionStatus.MATCHED, pageable(page, size)));
    }

    // Missing on one side
    @GetMapping("/unmatched")
    public ResponseEntity<List<Transaction>> getUnmatched(@RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        return asPage(repository.findByStatus(TransactionStatus.UNMATCHED, pageable(page, size)));
    }

    // Same reference, different amount
    @GetMapping("/discrepancies")
    public ResponseEntity<List<Transaction>> getDiscrepancies(@RequestParam(defaultValue = "0") int page,
                                                              @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        return asPage(repository.findByStatus(TransactionStatus.DISCREPANCY, pageable(page, size)));
    }

    // Payments flagged by anomaly detection, for someone to review
    @GetMapping("/flagged")
    public ResponseEntity<List<Transaction>> getFlagged(@RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        return asPage(repository.findByFlaggedTrue(pageable(page, size)));
    }

    // Sorted by id, so the same page always holds the same rows
    static Pageable pageable(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE), Sort.by("id"));
    }

    private ResponseEntity<List<Transaction>> asPage(Page<Transaction> result) {
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .body(result.getContent());
    }

    // Delete all transactions (for a fresh reconciliation run)
    @DeleteMapping("/clear")
    public String clearAll() {
        repository.deleteAll();
        return "All transactions cleared";
    }
}
