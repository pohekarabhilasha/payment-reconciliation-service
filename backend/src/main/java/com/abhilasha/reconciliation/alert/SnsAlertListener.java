package com.abhilasha.reconciliation.alert;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import software.amazon.awssdk.services.sns.SnsClient;

// Sends an alert to Amazon SNS for every flagged payment. SNS passes it to an SQS
// queue, where an alerting or review tool can pick it up.
public class SnsAlertListener {

    private static final Logger log = LoggerFactory.getLogger(SnsAlertListener.class);

    private final SnsClient sns;
    private final String topicArn;

    public SnsAlertListener(SnsClient sns, String topicArn) {
        this.sns = sns;
        this.topicArn = topicArn;
    }

    // AFTER_COMMIT: only alert once the payment is really saved, and keep the slow
    // network call outside the database transaction, so it doesn't hold a connection.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentFlagged(PaymentFlaggedEvent event) {
        String message = "Payment " + event.paymentReference() + " for account " + event.accountId()
                + " (" + event.amount() + ") was flagged: " + event.reason();
        try {
            sns.publish(r -> r.topicArn(topicArn).subject("Flagged payment").message(message));
        } catch (Exception e) {
            // The payment is already saved and flagged, so a failed alert is logged, not thrown
            log.error("Could not send alert for payment {}", event.paymentReference(), e);
        }
    }
}
