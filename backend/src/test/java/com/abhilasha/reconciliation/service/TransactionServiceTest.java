package com.abhilasha.reconciliation.service;

import com.abhilasha.reconciliation.dto.ImportResult;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import com.abhilasha.reconciliation.model.TransactionSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionRepository repository;

    @InjectMocks
    private TransactionService service;

    private MockMultipartFile csv(String rows) {
        String content = "reference,amount,transactionDate,description\n" + rows;
        return new MockMultipartFile("file", content.getBytes());
    }

    @Test
    void duplicateRows_shouldBeSkipped() throws Exception {
        Transaction existing = new Transaction();
        existing.setReference("TXN001");
        when(repository.findBySource(TransactionSource.INTERNAL)).thenReturn(List.of(existing));

        // TXN001 is already saved, TXN002 appears twice in the file
        ImportResult result = service.importCsv(csv("""
                TXN001,100.00,2026-06-29,Already saved
                TXN002,250.50,2026-06-29,New, with a comma
                TXN002,250.50,2026-06-29,Repeated
                """), TransactionSource.INTERNAL);

        assertEquals(1, result.imported());
        assertEquals(2, result.skipped());
    }

    @Test
    void invalidRow_shouldFail() {
        when(repository.findBySource(TransactionSource.BANK)).thenReturn(List.of());

        assertThrows(IllegalArgumentException.class,
                () -> service.importCsv(csv("TXN001,100.00\n"), TransactionSource.BANK));
    }
}
