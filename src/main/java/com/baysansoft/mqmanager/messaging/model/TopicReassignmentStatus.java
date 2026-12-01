package com.baysansoft.mqmanager.messaging.model;

/** Whether Kafka has only accepted the request, is moving replicas, or has finished. */
public enum TopicReassignmentStatus {
    ACCEPTED,
    IN_PROGRESS,
    COMPLETED
}
