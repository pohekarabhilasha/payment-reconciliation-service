package com.abhilasha.reconciliation.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

// A message that could not be processed, kept for someone to review
@Entity
@Table(name = "dead_letter_events")
public class DeadLetterEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String topic;

    private String messageKey;

    @Column(columnDefinition = "TEXT")
    private String payload;

    @Column(length = 1000)
    private String reason;

    @Column(nullable = false)
    private Instant receivedAt;

    protected DeadLetterEvent() {
    }

    public DeadLetterEvent(String topic, String messageKey, String payload, String reason) {
        this.topic = topic;
        this.messageKey = messageKey;
        this.payload = payload;
        this.reason = reason == null || reason.length() <= 1000 ? reason : reason.substring(0, 1000);
        this.receivedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getTopic() { return topic; }
    public String getMessageKey() { return messageKey; }
    public String getPayload() { return payload; }
    public String getReason() { return reason; }
    public Instant getReceivedAt() { return receivedAt; }
}
