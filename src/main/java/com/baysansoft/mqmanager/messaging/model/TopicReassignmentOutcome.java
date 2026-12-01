package com.baysansoft.mqmanager.messaging.model;

import java.util.List;

/** What Kafka accepted, and the progress state verified immediately after acceptance. */
public record TopicReassignmentOutcome(
        String topic,
        TopicReassignmentStatus status,
        List<TopicReplicaAssignment> targetAssignments,
        String note) {

    public TopicReassignmentOutcome {
        targetAssignments = List.copyOf(targetAssignments);
    }
}
