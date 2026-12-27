package com.abhilasha.ingestion.payment;

import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

@Service
public class PaymentService {

    private final PaymentRepository repository;
    private final PaymentPublisher publisher;

    public PaymentService(PaymentRepository repository, PaymentPublisher publisher) {
        this.repository = repository;
        this.publisher = publisher;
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
                // Another request with the same key saved first: treat this one as a repeat
                .onErrorResume(ConditionalCheckFailedException.class, e ->
                        repository.findByIdempotencyKey(idempotencyKey)
                                .flatMap(existing -> replay(existing, request)));
    }

    private Mono<PaymentResult> replay(PaymentRecord existing, PaymentRequest request) {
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
