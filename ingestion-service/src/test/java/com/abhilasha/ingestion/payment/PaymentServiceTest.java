package com.abhilasha.ingestion.payment;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// StepVerifier subscribes to the Mono and checks what it emits
@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository repository;

    @Mock
    private PaymentPublisher publisher;

    private PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(repository, publisher, new SimpleMeterRegistry());
    }

    private final PaymentRequest request = new PaymentRequest("PAY-1", "ACC-1", new BigDecimal("50.00"), "EUR");

    @Test
    void newKey_shouldSaveAndPublish() {
        when(repository.findByIdempotencyKey("K1")).thenReturn(Mono.empty());
        when(repository.insert(any())).thenAnswer(i -> Mono.just(i.getArgument(0)));
        when(publisher.publish(any())).thenReturn(Mono.empty());
        when(repository.markPublished(any())).thenAnswer(i -> Mono.just(((PaymentRecord) i.getArgument(0)).asPublished()));

        StepVerifier.create(service.create("K1", request))
                .expectNextMatches(result -> result.created() && result.record().published())
                .verifyComplete();
    }

    @Test
    void sameKeyAgain_shouldReturnFirstResultWithoutPublishing() {
        PaymentRecord existing = PaymentRecord.newAuthorized("K1", request).asPublished();
        when(repository.findByIdempotencyKey("K1")).thenReturn(Mono.just(existing));

        StepVerifier.create(service.create("K1", request))
                .expectNextMatches(result -> !result.created()
                        && result.record().paymentId().equals(existing.paymentId()))
                .verifyComplete();
        verify(publisher, never()).publish(any());
    }

    @Test
    void sameKeyDifferentPayment_shouldBeConflict() {
        PaymentRecord existing = PaymentRecord.newAuthorized("K1", request).asPublished();
        when(repository.findByIdempotencyKey("K1")).thenReturn(Mono.just(existing));
        PaymentRequest different = new PaymentRequest("PAY-1", "ACC-1", new BigDecimal("99.00"), "EUR");

        StepVerifier.create(service.create("K1", different))
                .expectError(PaymentConflictException.class)
                .verify();
    }

    @Test
    void savedButNotPublished_shouldPublishAgain() {
        PaymentRecord notSent = PaymentRecord.newAuthorized("K1", request);
        when(repository.findByIdempotencyKey("K1")).thenReturn(Mono.just(notSent));
        when(publisher.publish(any())).thenReturn(Mono.empty());
        when(repository.markPublished(any())).thenAnswer(i -> Mono.just(((PaymentRecord) i.getArgument(0)).asPublished()));

        StepVerifier.create(service.create("K1", request))
                .expectNextMatches(result -> !result.created() && result.record().published())
                .verifyComplete();
        verify(publisher).publish(notSent);
    }
}
