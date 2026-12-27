package com.abhilasha.reconciliation.service;

import com.abhilasha.reconciliation.model.TransactionSource;
import com.abhilasha.reconciliation.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnomalyDetectorTest {

    @Mock
    private TransactionRepository repository;

    private AnomalyDetector detector;

    @BeforeEach
    void setUp() {
        // Large limit 10000, 3x average, needs 3 past payments, max 5 per minute
        detector = new AnomalyDetector(repository, new BigDecimal("10000"), new BigDecimal("3"), 3, 5);
        lenient().when(repository.countByAccountIdAndReceivedAtAfter(eq("ACC-1"), any())).thenReturn(0L);
    }

    @Test
    void normalPayment_isNotFlagged() {
        when(repository.countByAccountIdAndSource("ACC-1", TransactionSource.INTERNAL)).thenReturn(5L);
        when(repository.averageAmount("ACC-1", TransactionSource.INTERNAL)).thenReturn(100.0);

        assertTrue(detector.check("ACC-1", new BigDecimal("120.00")).isEmpty());
    }

    @Test
    void veryLargePayment_isFlagged() {
        when(repository.countByAccountIdAndSource("ACC-1", TransactionSource.INTERNAL)).thenReturn(0L);

        List<String> reasons = detector.check("ACC-1", new BigDecimal("10000.00"));
        assertEquals(1, reasons.size());
        assertTrue(reasons.get(0).contains("large payment limit"));
    }

    @Test
    void moreThanThreeTimesTheAverage_isFlagged() {
        when(repository.countByAccountIdAndSource("ACC-1", TransactionSource.INTERNAL)).thenReturn(4L);
        when(repository.averageAmount("ACC-1", TransactionSource.INTERNAL)).thenReturn(50.0);

        List<String> reasons = detector.check("ACC-1", new BigDecimal("151.00"));
        assertTrue(reasons.get(0).contains("average"));
    }

    @Test
    void newAccount_isNotJudgedOnAverage() {
        // Only 1 past payment, so the average rule doesn't apply yet
        when(repository.countByAccountIdAndSource("ACC-1", TransactionSource.INTERNAL)).thenReturn(1L);

        assertTrue(detector.check("ACC-1", new BigDecimal("900.00")).isEmpty());
    }

    @Test
    void tooManyPaymentsInOneMinute_isFlagged() {
        when(repository.countByAccountIdAndSource("ACC-1", TransactionSource.INTERNAL)).thenReturn(0L);
        when(repository.countByAccountIdAndReceivedAtAfter(eq("ACC-1"), any())).thenReturn(5L);

        List<String> reasons = detector.check("ACC-1", new BigDecimal("10.00"));
        assertTrue(reasons.get(0).contains("one minute"));
    }
}
