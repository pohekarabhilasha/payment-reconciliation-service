package com.abhilasha.reconciliation.service;

import com.abhilasha.reconciliation.kafka.InvalidPaymentEventException;
import com.abhilasha.reconciliation.model.PaymentStatus;
import com.abhilasha.reconciliation.model.ProcessedEvent;
import com.abhilasha.reconciliation.model.Transaction;
import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.repository.ProcessedEventRepository;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentEventServiceTest {

    @Mock
    private TransactionRepository transactions;

    @Mock
    private ProcessedEventRepository processedEvents;

    private PaymentEventService service;

    @BeforeEach
    void setUp() {
        service = new PaymentEventService(transactions, processedEvents, JsonMapper.builder().build());
    }

    private String message(String eventId, String amount) {
        return """
                {"eventId":"%s","paymentReference":"PAY-1","accountId":"ACC-1",
                 "amount":%s,"currency":"EUR","occurredAt":"2026-12-27T10:00:00Z"}
                """.formatted(eventId, amount);
    }

    @Test
    void newEvent_shouldSavePaymentAsAuthorized() {
        when(processedEvents.existsById("E1")).thenReturn(false);
        when(transactions.existsBySourceAndReference(TransactionSource.INTERNAL, "PAY-1")).thenReturn(false);

        assertTrue(service.process(message("E1", "50.00")));

        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(saved.capture());
        assertEquals(PaymentStatus.AUTHORIZED, saved.getValue().getPaymentStatus());
        assertEquals("ACC-1", saved.getValue().getAccountId());
        assertEquals(0, new BigDecimal("50.00").compareTo(saved.getValue().getAmount()));
        verify(processedEvents).save(any(ProcessedEvent.class));
    }

    @Test
    void duplicateEvent_shouldBeSkipped() {
        when(processedEvents.existsById("E1")).thenReturn(true);

        assertFalse(service.process(message("E1", "50.00")));

        verify(transactions, never()).save(any());
    }

    @Test
    void brokenJson_shouldBeInvalid() {
        assertThrows(InvalidPaymentEventException.class, () -> service.process("not json"));
    }

    @Test
    void zeroAmount_shouldBeInvalid() {
        assertThrows(InvalidPaymentEventException.class, () -> service.process(message("E2", "0")));
    }
}
