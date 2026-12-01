package com.baysansoft.mqmanager.web.dto;

import java.util.List;

import com.baysansoft.mqmanager.messaging.model.CopyTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.DeleteTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.IncreaseTopicPartitionsOutcome;
import com.baysansoft.mqmanager.messaging.model.TopicBroker;
import com.baysansoft.mqmanager.messaging.model.TopicConfigProperty;
import com.baysansoft.mqmanager.messaging.model.TopicPartitionProperties;
import com.baysansoft.mqmanager.messaging.model.TopicProperties;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentOutcome;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentStatus;
import com.baysansoft.mqmanager.messaging.model.TopicReplicaAssignment;
import com.baysansoft.mqmanager.messaging.model.UpdateTopicConfigsOutcome;

/** Response shapes for Kafka topic administration. */
public final class TopicResponses {

    private TopicResponses() {
    }

    public record TopicPropertiesResponse(
            String name,
            boolean internal,
            int partitionCount,
            Short replicationFactor,
            List<TopicBroker> brokers,
            List<TopicPartitionProperties> partitions,
            List<TopicConfigProperty> configs,
            boolean reassignmentInProgress,
            String message,
            String note) {

        public static TopicPropertiesResponse from(TopicProperties properties) {
            boolean inProgress = properties.partitions().stream()
                    .anyMatch(TopicPartitionProperties::reassignmentInProgress);
            return new TopicPropertiesResponse(
                    properties.name(),
                    properties.internal(),
                    properties.partitionCount(),
                    properties.replicationFactor(),
                    properties.brokers(),
                    properties.partitions(),
                    properties.configs(),
                    inProgress,
                    "Inspected topic " + properties.name() + " with "
                            + properties.partitionCount() + " partition(s) and "
                            + properties.configs().size() + " effective config(s).",
                    properties.note());
        }
    }

    public record CopyTopicResponse(
            String sourceTopic,
            String name,
            int partitions,
            int replicationFactor,
            List<String> copiedConfigNames,
            String message,
            String note) {

        public static CopyTopicResponse from(CopyTopicOutcome outcome) {
            return new CopyTopicResponse(
                    outcome.sourceTopic(),
                    outcome.name(),
                    outcome.partitions(),
                    outcome.replicationFactor(),
                    outcome.copiedConfigNames(),
                    "Copied topic " + outcome.sourceTopic() + " to " + outcome.name() + " with "
                            + outcome.partitions() + " partition(s), replication factor "
                            + outcome.replicationFactor() + " and "
                            + outcome.copiedConfigNames().size() + " explicit config override(s).",
                    outcome.note());
        }
    }

    public record DeleteTopicResponse(String topic, String message, String note) {

        public static DeleteTopicResponse from(DeleteTopicOutcome outcome) {
            return new DeleteTopicResponse(
                    outcome.topic(),
                    "Kafka accepted the deletion request for topic " + outcome.topic() + ".",
                    outcome.note());
        }
    }

    public record UpdateTopicConfigsResponse(
            String topic,
            int changedConfigCount,
            List<TopicConfigProperty> configs,
            String message,
            String note) {

        public static UpdateTopicConfigsResponse from(UpdateTopicConfigsOutcome outcome) {
            return new UpdateTopicConfigsResponse(
                    outcome.topic(),
                    outcome.changedConfigCount(),
                    outcome.configs(),
                    "Updated " + outcome.changedConfigCount()
                            + " topic config override(s) on " + outcome.topic() + ".",
                    outcome.note());
        }
    }

    public record IncreaseTopicPartitionsResponse(
            String topic,
            int previousPartitionCount,
            int partitionCount,
            String message,
            String note) {

        public static IncreaseTopicPartitionsResponse from(IncreaseTopicPartitionsOutcome outcome) {
            return new IncreaseTopicPartitionsResponse(
                    outcome.topic(),
                    outcome.previousPartitionCount(),
                    outcome.partitionCount(),
                    "Increased topic " + outcome.topic() + " from "
                            + outcome.previousPartitionCount() + " to " + outcome.partitionCount()
                            + " partition(s).",
                    outcome.note());
        }
    }

    public record ReassignTopicPartitionsResponse(
            String topic,
            String status,
            List<TopicReplicaAssignment> targetAssignments,
            String message,
            String note) {

        public static ReassignTopicPartitionsResponse from(TopicReassignmentOutcome outcome) {
            String message = outcome.status() == TopicReassignmentStatus.COMPLETED
                    ? "Replica reassignment completed for " + outcome.targetAssignments().size()
                            + " partition(s) on " + outcome.topic() + "."
                    : "Replica reassignment is in progress for "
                            + outcome.targetAssignments().size() + " partition(s) on "
                            + outcome.topic() + ".";
            return new ReassignTopicPartitionsResponse(
                    outcome.topic(),
                    outcome.status().name(),
                    outcome.targetAssignments(),
                    message,
                    outcome.note());
        }
    }
}
