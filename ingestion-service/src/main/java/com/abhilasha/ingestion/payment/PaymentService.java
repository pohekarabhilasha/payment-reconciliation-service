package com.abhilasha.ingestion.payment;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

@Service
public class PaymentService {

    private final PaymentRepository repository;
    private final PaymentPublisher publisher;

    // Counters for Prometheus: payments_accepted_total and payments_replayed_total
    private final Counter accepted;
    private final Counter replayed;

    public PaymentService(PaymentRepository repository, PaymentPublisher publisher, MeterRegistry meterRegistry) {
        this.repository = repository;
        this.publisher = publisher;
        this.accepted = Counter.builder("payments.accepted").description("New payments accepted").register(meterRegistry);
        this.replayed = Counter.builder("payments.replayed").description("Requests that reused an Idempotency-Key").register(meterRegistry);
    }

    // Nothing here blocks: each step returns a Mono, and the next step runs when it completes.
    public Mono<PaymentResult> create(String idempotencyKey, PaymentRequest request) {
        return repository.findByIdempotencyKey(idempotencyKey)
                // Key seen before: return the first result instead of creating a second payment
                .flatMap(existing -> replay(existing, request))
                // Key not seen: create a new payment. defer() so this only runs when needed.
                .switchIfEmpty(Mono.defer(() -> createNew(idempotencyKey, request)));
    }

    private Mono<PaymentResult> createNew(String idempotencyKey, PaymentRequest request) {
        PaymentRecord record = PaymentRecord.newAuthorized(idempotencyKey, request);
        return repository.insert(record)
                .flatMap(this::publishAndMark)
                .map(published -> new PaymentResult(published, true))
                .doOnNext(result -> accepted.increment())
                // Another request with the same key saved first: treat this one as a repeat
                .onErrorResume(ConditionalCheckFailedException.class, e ->
                        repository.findByIdempotencyKey(idempotencyKey)
                                .flatMap(existing -> replay(existing, request)));
    }

    private Mono<PaymentResult> replay(PaymentRecord existing, PaymentRequest request) {
        replayed.increment();
        if (!existing.matches(request)) {
            return Mono.error(new PaymentConflictException(
                    "Idempotency-Key was already used for a different payment"));
        }
        // Saved last time, but Kafka failed: publish again. The eventId is the same,
        // so if the first message did arrive, App 2 skips this one.
        if (!existing.published()) {
            return publishAndMark(existing).map(published -> new PaymentResult(published, false));
        }
        return Mono.just(new PaymentResult(existing, false));
    }

    private Mono<PaymentRecord> publishAndMark(PaymentRecord record) {
        return publisher.publish(record).then(repository.markPublished(record));
    }
}
