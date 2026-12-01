package com.baysansoft.mqmanager.messaging.model;

/** The partition count read back after Kafka accepted a partition increase. */
public record IncreaseTopicPartitionsOutcome(
        String topic,
        int previousPartitionCount,
        int partitionCount,
        String note) {
}
