package com.abhilasha.ingestion.payment;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.TimeoutException;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    // Returns a Mono, so WebFlux sends the response when it is ready
    // and the thread is free for other requests in the meantime.
    // 202 Accepted: the payment is authorized and handed on; settlement happens later.
    // 200 OK: the same Idempotency-Key was sent again, so this is the first result.
    @PostMapping
    public Mono<ResponseEntity<PaymentResponse>> create(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                                        @Valid @RequestBody PaymentRequest request) {
        return service.create(idempotencyKey, request)
                .map(result -> ResponseEntity
                        .status(result.created() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                        .body(PaymentResponse.from(result.record())));
    }

    @ExceptionHandler(PaymentConflictException.class)
    public ResponseEntity<Map<String, String>> conflict(PaymentConflictException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    // Kafka didn't answer in time. The payment is saved, so retrying with the same key is safe.
    @ExceptionHandler(TimeoutException.class)
    public ResponseEntity<Map<String, String>> unavailable(TimeoutException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "Payment saved but not sent yet. Retry with the same Idempotency-Key."));
    }
}
