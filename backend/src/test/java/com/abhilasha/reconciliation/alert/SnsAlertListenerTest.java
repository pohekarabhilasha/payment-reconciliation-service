package com.abhilasha.reconciliation.alert;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;

import java.math.BigDecimal;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SnsAlertListenerTest {

    private static final String TOPIC = "arn:aws:sns:eu-west-1:123456789012:payment-alerts";

    @Test
    @SuppressWarnings("unchecked")
    void flaggedPayment_isSentToSns() {
        SnsClient sns = mock(SnsClient.class);
        new SnsAlertListener(sns, TOPIC).onPaymentFlagged(
                new PaymentFlaggedEvent("PAY-9", "ACC-9", new BigDecimal("25000.00"), "Amount is too large"));

        ArgumentCaptor<Consumer<PublishRequest.Builder>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(sns).publish(captor.capture());
        PublishRequest.Builder builder = PublishRequest.builder();
        captor.getValue().accept(builder);
        PublishRequest request = builder.build();
        assertEquals(TOPIC, request.topicArn());
        assertTrue(request.message().contains("PAY-9"));
        assertTrue(request.message().contains("Amount is too large"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void snsFailure_isLoggedNotThrown() {
        SnsClient sns = mock(SnsClient.class);
        when(sns.publish(any(Consumer.class))).thenThrow(new RuntimeException("SNS is down"));

        new SnsAlertListener(sns, TOPIC).onPaymentFlagged(
                new PaymentFlaggedEvent("PAY-9", "ACC-9", BigDecimal.TEN, "reason"));
    }
}
