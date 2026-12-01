package com.baysansoft.mqmanager.messaging.model;

import java.util.List;
import java.util.Objects;

/** A complete set of requested replica targets for the named partitions of one topic. */
public record ReassignTopicPartitionsCommand(
        String topic,
        List<TopicReplicaAssignment> assignments) {

    public ReassignTopicPartitionsCommand {
        Objects.requireNonNull(topic, "topic");
        assignments = List.copyOf(assignments);
    }
}
