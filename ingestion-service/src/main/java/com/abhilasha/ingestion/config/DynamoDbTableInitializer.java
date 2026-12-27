package com.abhilasha.ingestion.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

import java.util.concurrent.CompletionException;

// Creates the table on startup for local runs and tests.
// On AWS, Terraform creates it instead, so this is switched off there.
@Component
@ConditionalOnProperty(name = "app.dynamodb.create-table", havingValue = "true")
public class DynamoDbTableInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DynamoDbTableInitializer.class);

    private final DynamoDbAsyncClient dynamoDb;
    private final String tableName;

    public DynamoDbTableInitializer(DynamoDbAsyncClient dynamoDb, @Value("${app.dynamodb.table}") String tableName) {
        this.dynamoDb = dynamoDb;
        this.tableName = tableName;
    }

    // Runs once at startup, not on an event loop thread, so waiting with join() is fine here
    @Override
    public void run(ApplicationArguments args) {
        try {
            dynamoDb.describeTable(r -> r.tableName(tableName)).join();
            log.info("DynamoDB table {} already exists", tableName);
        } catch (CompletionException e) {
            if (!(e.getCause() instanceof ResourceNotFoundException)) {
                throw e;
            }
            dynamoDb.createTable(r -> r.tableName(tableName)
                    .keySchema(KeySchemaElement.builder().attributeName("idempotencyKey").keyType(KeyType.HASH).build())
                    .attributeDefinitions(AttributeDefinition.builder()
                            .attributeName("idempotencyKey").attributeType(ScalarAttributeType.S).build())
                    .billingMode(BillingMode.PAY_PER_REQUEST)).join();
            log.info("Created DynamoDB table {}", tableName);
        }
    }
}
