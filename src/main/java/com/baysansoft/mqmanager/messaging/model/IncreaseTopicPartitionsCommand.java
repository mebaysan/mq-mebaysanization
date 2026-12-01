package com.baysansoft.mqmanager.messaging.model;

import java.util.Objects;

/** A request to raise one topic's total partition count. */
public record IncreaseTopicPartitionsCommand(String topic, int totalPartitionCount) {

    public IncreaseTopicPartitionsCommand {
        Objects.requireNonNull(topic, "topic");
    }
}
