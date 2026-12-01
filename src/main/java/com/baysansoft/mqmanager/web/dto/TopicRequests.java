package com.baysansoft.mqmanager.web.dto;

import java.util.HashSet;
import java.util.List;

import com.baysansoft.mqmanager.messaging.model.CopyTopicCommand;
import com.baysansoft.mqmanager.messaging.model.IncreaseTopicPartitionsCommand;
import com.baysansoft.mqmanager.messaging.model.ReassignTopicPartitionsCommand;
import com.baysansoft.mqmanager.messaging.model.TopicConfigChange;
import com.baysansoft.mqmanager.messaging.model.TopicReplicaAssignment;
import com.baysansoft.mqmanager.messaging.model.UpdateTopicConfigsCommand;
import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/** JSON request shapes for Kafka-only topic administration. */
public final class TopicRequests {

    private TopicRequests() {
    }

    public record CopyTopicRequest(
            @NotBlank(message = "is required") String sourceTopic,
            @NotBlank(message = "is required") String name) {

        public CopyTopicCommand toCommand() {
            return new CopyTopicCommand(sourceTopic.trim(), name.trim());
        }
    }

    public record UpdateTopicConfigsRequest(
            @NotEmpty(message = "must contain at least one change")
            @Valid List<ConfigChangeRequest> changes) {

        @JsonIgnore
        @AssertTrue(message = "must not name the same configuration more than once")
        public boolean hasUniqueNames() {
            if (changes == null) {
                return true;
            }
            HashSet<String> names = new HashSet<>();
            return changes.stream()
                    .filter(change -> change != null && change.name() != null)
                    .map(change -> change.name().trim())
                    .allMatch(names::add);
        }

        public UpdateTopicConfigsCommand toCommand(String topic) {
            return new UpdateTopicConfigsCommand(topic, changes.stream()
                    .map(ConfigChangeRequest::toChange)
                    .toList());
        }
    }

    public record ConfigChangeRequest(
            @NotBlank(message = "is required") String name,
            String value,
            @NotNull(message = "is required") TopicConfigChange.Operation operation) {

        @JsonIgnore
        @AssertTrue(message = "must provide a value for SET and no value for DELETE")
        public boolean hasValidValue() {
            return operation == null
                    || (operation == TopicConfigChange.Operation.SET ? value != null : value == null);
        }

        private TopicConfigChange toChange() {
            return new TopicConfigChange(name.trim(), value, operation);
        }
    }

    public record IncreaseTopicPartitionsRequest(
            @Min(value = 1, message = "must be at least 1") int totalPartitionCount) {

        public IncreaseTopicPartitionsCommand toCommand(String topic) {
            return new IncreaseTopicPartitionsCommand(topic, totalPartitionCount);
        }
    }

    public record ReassignTopicPartitionsRequest(
            @NotEmpty(message = "must contain at least one assignment")
            @Valid List<PartitionAssignmentRequest> assignments) {

        @JsonIgnore
        @AssertTrue(message = "must not name the same partition more than once")
        public boolean hasUniquePartitions() {
            if (assignments == null) {
                return true;
            }
            HashSet<Integer> partitions = new HashSet<>();
            return assignments.stream()
                    .filter(assignment -> assignment != null)
                    .allMatch(assignment -> partitions.add(assignment.partition()));
        }

        public ReassignTopicPartitionsCommand toCommand(String topic) {
            return new ReassignTopicPartitionsCommand(topic, assignments.stream()
                    .map(assignment -> new TopicReplicaAssignment(
                            assignment.partition(), assignment.replicaBrokerIds()))
                    .toList());
        }
    }

    public record PartitionAssignmentRequest(
            @Min(value = 0, message = "must be at least 0") int partition,
            @NotEmpty(message = "must contain at least one broker ID")
            List<@NotNull(message = "must not contain null") @Min(value = 0,
                    message = "must be at least 0") Integer> replicaBrokerIds) {
    }
}
