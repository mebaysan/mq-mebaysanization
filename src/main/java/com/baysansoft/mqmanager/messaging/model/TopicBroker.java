package com.baysansoft.mqmanager.messaging.model;

/** One broker visible to the Kafka admin client, without exposing Kafka client types above this seam. */
public record TopicBroker(int id, String host, int port, String rack) {
}
