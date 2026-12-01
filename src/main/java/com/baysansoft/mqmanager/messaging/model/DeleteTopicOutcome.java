package com.baysansoft.mqmanager.messaging.model;

/**
 * What Kafka accepted for topic deletion.
 *
 * <p>Acceptance is not completion: brokers can continue to expose metadata or retain segment files while
 * the asynchronous deletion finishes. The note keeps that distinction visible to every client.
 */
public record DeleteTopicOutcome(String topic, String note) {
}
