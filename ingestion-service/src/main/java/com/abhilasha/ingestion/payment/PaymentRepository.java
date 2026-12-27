package com.abhilasha.ingestion.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

// Talks to DynamoDB with the async client, so no thread waits for the database.
// Each call returns a CompletableFuture, which Mono.fromFuture turns into a Mono.
@Repository
public class PaymentRepository {

    private final DynamoDbAsyncClient dynamoDb;
    private final String tableName;

    public PaymentRepository(DynamoDbAsyncClient dynamoDb, @Value("${app.dynamodb.table}") String tableName) {
        this.dynamoDb = dynamoDb;
        this.tableName = tableName;
    }

    // Empty Mono when there is no payment for this key
    public Mono<PaymentRecord> findByIdempotencyKey(String idempotencyKey) {
        GetItemRequest request = GetItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("idempotencyKey", AttributeValue.fromS(idempotencyKey)))
                .consistentRead(true)
                .build();
        return Mono.fromFuture(() -> dynamoDb.getItem(request))
                .filter(response -> response.hasItem() && !response.item().isEmpty())
                .map(response -> fromItem(response.item()));
    }

    // Fails with ConditionalCheckFailedException if the key already exists,
    // so two requests racing with the same key can't both create a payment
    public Mono<PaymentRecord> insert(PaymentRecord record) {
        PutItemRequest request = PutItemRequest.builder()
                .tableName(tableName)
                .item(toItem(record))
                .conditionExpression("attribute_not_exists(idempotencyKey)")
                .build();
        return Mono.fromFuture(() -> dynamoDb.putItem(request)).thenReturn(record);
    }

    public Mono<PaymentRecord> markPublished(PaymentRecord record) {
        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("idempotencyKey", AttributeValue.fromS(record.idempotencyKey())))
                .updateExpression("SET published = :true")
                .expressionAttributeValues(Map.of(":true", AttributeValue.fromBool(true)))
                .build();
        return Mono.fromFuture(() -> dynamoDb.updateItem(request)).thenReturn(record.asPublished());
    }

    private Map<String, AttributeValue> toItem(PaymentRecord r) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("idempotencyKey", AttributeValue.fromS(r.idempotencyKey()));
        item.put("paymentId", AttributeValue.fromS(r.paymentId()));
        item.put("eventId", AttributeValue.fromS(r.eventId()));
        item.put("paymentReference", AttributeValue.fromS(r.paymentReference()));
        item.put("accountId", AttributeValue.fromS(r.accountId()));
        // DynamoDB numbers are sent as strings, so no precision is lost
        item.put("amount", AttributeValue.fromN(r.amount().toPlainString()));
        item.put("currency", AttributeValue.fromS(r.currency()));
        item.put("status", AttributeValue.fromS(r.status()));
        item.put("published", AttributeValue.fromBool(r.published()));
        item.put("createdAt", AttributeValue.fromS(r.createdAt().toString()));
        return item;
    }

    private PaymentRecord fromItem(Map<String, AttributeValue> item) {
        return new PaymentRecord(
                item.get("idempotencyKey").s(),
                item.get("paymentId").s(),
                item.get("eventId").s(),
                item.get("paymentReference").s(),
                item.get("accountId").s(),
                new BigDecimal(item.get("amount").n()),
                item.get("currency").s(),
                item.get("status").s(),
                Boolean.TRUE.equals(item.get("published").bool()),
                Instant.parse(item.get("createdAt").s()));
    }
}
