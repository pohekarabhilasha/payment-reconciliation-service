package com.abhilasha.reconciliation.controller;

import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.model.TransactionStatus;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import com.abhilasha.reconciliation.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransactionControllerTest {

    private final TransactionRepository repository = mock(TransactionRepository.class);
    private final TransactionController controller = new TransactionController(mock(TransactionService.class), repository);

    @Test
    void listReturnsOnePageAndTheTotalInAHeader() {
        Page<Transaction> page = new PageImpl<>(List.of(new Transaction()), Pageable.ofSize(1), 42);
        when(repository.findByStatus(eq(TransactionStatus.UNMATCHED), any(Pageable.class))).thenReturn(page);

        ResponseEntity<List<Transaction>> response = controller.getUnmatched(0, 1);

        assertEquals(1, response.getBody().size());
        assertEquals("42", response.getHeaders().getFirst("X-Total-Count"));
    }

    @Test
    void pageSizeIsCapped() {
        when(repository.findByStatus(eq(TransactionStatus.MATCHED), any(Pageable.class))).thenReturn(Page.empty());

        controller.getMatched(0, 1_000_000);

        ArgumentCaptor<Pageable> asked = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByStatus(eq(TransactionStatus.MATCHED), asked.capture());
        assertEquals(TransactionController.MAX_PAGE_SIZE, asked.getValue().getPageSize());
    }

    @Test
    void negativePageBecomesFirstPage() {
        assertEquals(0, TransactionController.pageable(-3, 10).getPageNumber());
    }
}
