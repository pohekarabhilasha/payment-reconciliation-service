package com.abhilasha.ingestion.payment;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Full request through the real app, with a real Kafka and DynamoDB Local in Docker
@Testcontainers
@SpringBootTest(properties = "jwt.secret=" + PaymentApiTest.SECRET)
class PaymentApiTest {

    static final String SECRET = "test-only-secret-that-is-long-enough-123";

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.0.0");

    @Container
    static GenericContainer<?> dynamoDb = new GenericContainer<>("amazon/dynamodb-local:latest")
            .withCommand("-jar DynamoDBLocal.jar -inMemory -sharedDb")
            .withExposedPorts(8000);

    @DynamicPropertySource
    static void dynamoDbProperties(DynamicPropertyRegistry registry) {
        registry.add("app.dynamodb.endpoint",
                () -> "http://" + dynamoDb.getHost() + ":" + dynamoDb.getMappedPort(8000));
    }

    @Autowired
    private ApplicationContext context;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).build();
    }

    private String token() {
        return Jwts.builder().subject("demo")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private WebTestClient.ResponseSpec post(String key, String body) {
        return client.post().uri("/api/payments")
                .header("Authorization", "Bearer " + token())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange();
    }

    private String body(String reference, String accountId, String amount) {
        return """
                {"paymentReference":"%s","accountId":"%s","amount":%s,"currency":"EUR"}
                """.formatted(reference, accountId, amount);
    }

    // Reads everything on the topic and keeps the messages for one account
    private List<ConsumerRecord<String, String>> messagesFor(String accountId) {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(PaymentPublisher.TOPIC));
            long end = System.currentTimeMillis() + 8000;
            while (System.currentTimeMillis() < end) {
                consumer.poll(Duration.ofMillis(500)).forEach(r -> {
                    if (accountId.equals(r.key())) {
                        found.add(r);
                    }
                });
            }
        }
        return found;
    }

    @Test
    void newPayment_isAcceptedAndPublishedWithAccountKey() {
        String account = "ACC-" + UUID.randomUUID();
        post(UUID.randomUUID().toString(), body("PAY-1", account, "50.00"))
                .expectStatus().isAccepted()
                .expectBody()
                .jsonPath("$.status").isEqualTo("AUTHORIZED")
                .jsonPath("$.accountId").isEqualTo(account);

        List<ConsumerRecord<String, String>> messages = messagesFor(account);
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).value().contains("\"paymentReference\":\"PAY-1\""));
    }

    @Test
    void sameIdempotencyKeyTwice_createsOnePayment() {
        String account = "ACC-" + UUID.randomUUID();
        String key = UUID.randomUUID().toString();

        Map<?, ?> first = post(key, body("PAY-2", account, "75.00"))
                .expectStatus().isAccepted().expectBody(Map.class).returnResult().getResponseBody();
        Map<?, ?> second = post(key, body("PAY-2", account, "75.00"))
                .expectStatus().isOk().expectBody(Map.class).returnResult().getResponseBody();

        assertEquals(first.get("paymentId"), second.get("paymentId"));
        assertEquals(1, messagesFor(account).size());
    }

    @Test
    void sameKeyDifferentAmount_isConflict() {
        String key = UUID.randomUUID().toString();
        post(key, body("PAY-3", "ACC-3", "10.00")).expectStatus().isAccepted();
        post(key, body("PAY-3", "ACC-3", "99.00")).expectStatus().isEqualTo(409);
    }

    @Test
    void negativeAmount_isBadRequest() {
        post(UUID.randomUUID().toString(), body("PAY-4", "ACC-4", "-5.00")).expectStatus().isBadRequest();
    }

    @Test
    void metrics_areAvailableForPrometheusWithoutToken() {
        post(UUID.randomUUID().toString(), body("PAY-6", "ACC-6", "10.00")).expectStatus().isAccepted();

        client.get().uri("/actuator/prometheus")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(text -> assertTrue(text.contains("payments_accepted_total")));
    }

    @Test
    void missingToken_isUnauthorized() {
        client.post().uri("/api/payments")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body("PAY-5", "ACC-5", "10.00"))
                .exchange()
                .expectStatus().isUnauthorized();
    }
}
