package com.baysansoft.mqmanager.kafka;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.AlterConfigsOptions;
import org.apache.kafka.clients.admin.AlterPartitionReassignmentsOptions;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.CreatePartitionsOptions;
import org.apache.kafka.clients.admin.CreateTopicsOptions;
import org.apache.kafka.clients.admin.DeleteTopicsOptions;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.apache.kafka.clients.admin.DescribeConfigsOptions;
import org.apache.kafka.clients.admin.DescribeTopicsOptions;
import org.apache.kafka.clients.admin.ListPartitionReassignmentsOptions;
import org.apache.kafka.clients.admin.NewPartitionReassignment;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.PartitionReassignment;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.baysansoft.mqmanager.config.MqManagerProperties;
import com.baysansoft.mqmanager.domain.ConnectionProfile;
import com.baysansoft.mqmanager.jms.BrokerPasswordResolver;
import com.baysansoft.mqmanager.messaging.model.CopyTopicCommand;
import com.baysansoft.mqmanager.messaging.model.CopyTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.DeleteTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.IncreaseTopicPartitionsCommand;
import com.baysansoft.mqmanager.messaging.model.IncreaseTopicPartitionsOutcome;
import com.baysansoft.mqmanager.messaging.model.ReassignTopicPartitionsCommand;
import com.baysansoft.mqmanager.messaging.model.TopicBroker;
import com.baysansoft.mqmanager.messaging.model.TopicConfigChange;
import com.baysansoft.mqmanager.messaging.model.TopicConfigProperty;
import com.baysansoft.mqmanager.messaging.model.TopicPartitionProperties;
import com.baysansoft.mqmanager.messaging.model.TopicProperties;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentOutcome;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentStatus;
import com.baysansoft.mqmanager.messaging.model.TopicReplicaAssignment;
import com.baysansoft.mqmanager.messaging.model.UpdateTopicConfigsCommand;
import com.baysansoft.mqmanager.messaging.model.UpdateTopicConfigsOutcome;
import com.baysansoft.mqmanager.web.MqOperationException;

/**
 * Kafka admin operations that are shaped around one short-lived admin client per request.
 *
 * <p>The main messaging class remains focused on record I/O. This type owns the topic/config/admin
 * result mapping that no other provider has, and it intentionally keeps every
 * {@code org.apache.kafka.clients.admin} type inside the {@code kafka} package.
 */
@Component
public class KafkaTopicAdminOperations {

    private static final Logger log = LoggerFactory.getLogger(KafkaTopicAdminOperations.class);

    private final KafkaClientFactory clientFactory;
    private final BrokerPasswordResolver passwordResolver;
    private final KafkaErrorTranslator errorTranslator;
    private final MqManagerProperties properties;

    public KafkaTopicAdminOperations(KafkaClientFactory clientFactory,
                                     BrokerPasswordResolver passwordResolver,
                                     KafkaErrorTranslator errorTranslator,
                                     MqManagerProperties properties) {
        this.clientFactory = clientFactory;
        this.passwordResolver = passwordResolver;
        this.errorTranslator = errorTranslator;
        this.properties = properties;
    }

    public TopicProperties inspectTopic(ConnectionProfile profile, String topic) {
        return withAdmin(profile, "inspect the topic", admin -> inspectTopic(admin, topic));
    }

    public CopyTopicOutcome copyTopic(ConnectionProfile profile, CopyTopicCommand command) {
        return withAdmin(profile, "copy the topic", admin -> copyTopic(admin, command));
    }

    public DeleteTopicOutcome deleteTopic(ConnectionProfile profile, String topic) {
        return withAdmin(profile, "delete the topic", admin -> deleteTopic(admin, topic));
    }

    public UpdateTopicConfigsOutcome updateTopicConfigs(ConnectionProfile profile,
            UpdateTopicConfigsCommand command) {
        return withAdmin(profile, "update the topic configuration",
                admin -> updateTopicConfigs(admin, command));
    }

    public IncreaseTopicPartitionsOutcome increaseTopicPartitions(ConnectionProfile profile,
            IncreaseTopicPartitionsCommand command) {
        return withAdmin(profile, "increase the topic partition count",
                admin -> increaseTopicPartitions(admin, command));
    }

    public TopicReassignmentOutcome reassignTopicPartitions(ConnectionProfile profile,
            ReassignTopicPartitionsCommand command) {
        return withAdmin(profile, "reassign topic replicas",
                admin -> reassignTopicPartitions(admin, command));
    }

    private TopicProperties inspectTopic(Admin admin, String topic) throws Exception {
        Deadline deadline = Deadline.from(apiTimeout());

        DescribeTopicsOptions topicOptions = new DescribeTopicsOptions();
        topicOptions.timeoutMs(apiTimeoutMs());
        KafkaFuture<Map<String, TopicDescription>> descriptionFuture = admin
                .describeTopics(List.of(topic), topicOptions)
                .allTopicNames();

        ConfigResource resource = topicResource(topic);
        DescribeConfigsOptions configOptions = describeConfigOptions();
        KafkaFuture<Map<ConfigResource, Config>> configFuture = admin
                .describeConfigs(List.of(resource), configOptions)
                .all();

        DescribeClusterOptions clusterOptions = new DescribeClusterOptions();
        clusterOptions.timeoutMs(apiTimeoutMs());
        KafkaFuture<Collection<Node>> nodesFuture = admin.describeCluster(clusterOptions).nodes();

        TopicDescription description = requireTopic(descriptionFuture, topic, deadline);
        List<TopicPartition> topicPartitions = description.partitions().stream()
                .map(partition -> new TopicPartition(topic, partition.partition()))
                .toList();

        ListPartitionReassignmentsOptions reassignmentOptions =
                new ListPartitionReassignmentsOptions();
        reassignmentOptions.timeoutMs(apiTimeoutMs());
        KafkaFuture<Map<TopicPartition, PartitionReassignment>> reassignmentFuture = admin
                .listPartitionReassignments(Optional.of(Set.copyOf(topicPartitions)),
                        reassignmentOptions)
                .reassignments();

        Config config = deadline.await(configFuture).get(resource);
        Collection<Node> nodes = deadline.await(nodesFuture);
        Map<TopicPartition, PartitionReassignment> reassignments =
                deadline.await(reassignmentFuture);
        if (config == null) {
            throw new MqOperationException("BROKER_ERROR", HttpStatus.BAD_GATEWAY,
                    "Kafka returned topic metadata but no configuration for '" + topic + "'.");
        }

        Short replicationFactor = uniformReplicationFactor(description);
        List<TopicBroker> brokers = nodes.stream()
                .sorted(Comparator.comparingInt(Node::id))
                .map(node -> new TopicBroker(node.id(), node.host(), node.port(),
                        node.hasRack() ? node.rack() : null))
                .toList();
        List<TopicPartitionProperties> partitions = description.partitions().stream()
                .sorted(Comparator.comparingInt(TopicPartitionInfo::partition))
                .map(partition -> toPartitionProperties(topic, partition, reassignments))
                .toList();
        List<TopicConfigProperty> configs = toConfigProperties(config);

        return new TopicProperties(description.name(), description.isInternal(),
                description.partitions().size(), replicationFactor, brokers, partitions, configs,
                "Effective configuration and replica topology were read from the Kafka admin API. "
                        + "Sensitive values remain masked, and inherited values can change when a "
                        + "broker default changes.");
    }

    private CopyTopicOutcome copyTopic(Admin admin, CopyTopicCommand command) throws Exception {
        Deadline deadline = Deadline.from(apiTimeout());
        TopicDescription description = requireTopic(
                admin.describeTopics(List.of(command.sourceTopic()),
                                describeTopicsOptions()).allTopicNames(),
                command.sourceTopic(), deadline);
        Config config = deadline.await(
                admin.describeConfigs(List.of(topicResource(command.sourceTopic())),
                                describeConfigOptions()).all())
                .get(topicResource(command.sourceTopic()));
        if (config == null) {
            throw new MqOperationException("BROKER_ERROR", HttpStatus.BAD_GATEWAY,
                    "Kafka returned topic metadata but no configuration for '"
                            + command.sourceTopic() + "'.");
        }

        Short sourceReplicationFactor = uniformReplicationFactor(description);
        if (sourceReplicationFactor == null) {
            throw new MqOperationException("TOPIC_COPY_NOT_SUPPORTED", HttpStatus.CONFLICT,
                    "Topic '" + command.sourceTopic()
                            + "' has different replication factors across its partitions, so copying "
                            + "one uniform replication factor would change its properties.");
        }

        List<TopicConfigProperty> configs = toConfigProperties(config);
        if (configs.stream().anyMatch(configEntry ->
                configEntry.dynamicTopicOverride()
                        && (configEntry.sensitive() || configEntry.value() == null))) {
            throw new MqOperationException("TOPIC_COPY_SENSITIVE_CONFIG", HttpStatus.CONFLICT,
                    "Topic '" + command.sourceTopic()
                            + "' has a sensitive topic-level override whose value Kafka does not "
                            + "return. It cannot be copied faithfully, so no new topic was created.");
        }

        Map<String, String> copiedConfigs = configs.stream()
                .filter(TopicConfigProperty::dynamicTopicOverride)
                .sorted(Comparator.comparing(TopicConfigProperty::name))
                .collect(Collectors.toMap(TopicConfigProperty::name, TopicConfigProperty::value,
                        (left, right) -> left, LinkedHashMap::new));
        NewTopic newTopic = new NewTopic(command.name(), description.partitions().size(),
                sourceReplicationFactor);
        if (!copiedConfigs.isEmpty()) {
            newTopic.configs(copiedConfigs);
        }

        deadline.await(admin.createTopics(List.of(newTopic),
                new CreateTopicsOptions().timeoutMs(apiTimeoutMs())).all());
        log.info("Copied topic '{}' to '{}' with {} partition(s), replication factor {}, {} config(s)",
                command.sourceTopic(), command.name(), description.partitions().size(),
                sourceReplicationFactor, copiedConfigs.size());
        return new CopyTopicOutcome(command.sourceTopic(), command.name(),
                description.partitions().size(), sourceReplicationFactor,
                copiedConfigs.keySet().stream().toList(),
                "Copied the logical properties observed on the source topic. The cluster selected "
                        + "replica placement for the new topic; broker IDs are not copied.");
    }

    private DeleteTopicOutcome deleteTopic(Admin admin, String topic) throws Exception {
        Deadline deadline = Deadline.from(apiTimeout());
        DeleteTopicsOptions options = new DeleteTopicsOptions();
        options.timeoutMs(apiTimeoutMs());
        deadline.await(admin.deleteTopics(List.of(topic), options).all());
        log.info("Kafka accepted the deletion request for topic '{}'", topic);
        return new DeleteTopicOutcome(topic,
                "Kafka accepted the request. Topic metadata can remain visible briefly, and segment "
                        + "files can remain on disk while brokers finish deletion.");
    }

    private UpdateTopicConfigsOutcome updateTopicConfigs(Admin admin,
            UpdateTopicConfigsCommand command) throws Exception {
        if (command.changes().isEmpty()) {
            throw invalidRequest("TOPIC_CONFIG_CHANGES_REQUIRED",
                    "At least one topic configuration change is required.");
        }

        Deadline deadline = Deadline.from(apiTimeout());
        ConfigResource resource = topicResource(command.topic());
        Config current = deadline.await(admin.describeConfigs(List.of(resource),
                describeConfigOptions()).all()).get(resource);
        if (current == null) {
            throw new MqOperationException("QUEUE_NOT_FOUND", HttpStatus.NOT_FOUND,
                    "Topic '" + command.topic() + "' was not visible when its configuration was read.");
        }
        Map<String, ConfigEntry> entriesByName = current.entries().stream()
                .collect(Collectors.toMap(ConfigEntry::name, entry -> entry));

        Set<String> names = new HashSet<>();
        List<AlterConfigOp> operations = new ArrayList<>();
        for (TopicConfigChange change : command.changes()) {
            String name = change.name().trim();
            if (name.isEmpty()) {
                throw invalidRequest("TOPIC_CONFIG_NAME_REQUIRED",
                        "Every configuration name must be non-blank.");
            }
            if (!names.add(name)) {
                throw invalidRequest("TOPIC_CONFIG_DUPLICATE",
                        "Configuration '" + name + "' was supplied more than once.");
            }
            ConfigEntry currentEntry = entriesByName.get(name);
            if (currentEntry == null) {
                throw invalidRequest("TOPIC_CONFIG_UNKNOWN",
                        "Kafka did not report a configuration named '" + name + "' for this topic.");
            }
            if (currentEntry.isReadOnly()) {
                throw invalidRequest("TOPIC_CONFIG_READ_ONLY",
                        "Configuration '" + name + "' is read-only for this topic.");
            }
            if (change.operation() == TopicConfigChange.Operation.DELETE
                    && currentEntry.source() != ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG) {
                throw invalidRequest("TOPIC_CONFIG_NOT_OVERRIDDEN",
                        "Configuration '" + name
                                + "' has no topic-level override to remove; it is already inherited.");
            }
            AlterConfigOp.OpType operation = change.operation() == TopicConfigChange.Operation.SET
                    ? AlterConfigOp.OpType.SET
                    : AlterConfigOp.OpType.DELETE;
            String value = operation == AlterConfigOp.OpType.SET ? change.value() : null;
            operations.add(new AlterConfigOp(new ConfigEntry(name, value), operation));
        }

        AlterConfigsOptions options = new AlterConfigsOptions();
        options.timeoutMs(apiTimeoutMs());
        deadline.await(admin.incrementalAlterConfigs(Map.of(resource, operations), options).all());
        Config refreshed = deadline.await(admin.describeConfigs(List.of(resource),
                describeConfigOptions()).all()).get(resource);
        if (refreshed == null) {
            throw new MqOperationException("BROKER_ERROR", HttpStatus.BAD_GATEWAY,
                    "Kafka accepted the configuration update but did not return the refreshed topic "
                            + "configuration.");
        }

        log.info("Changed {} topic configuration override(s) on '{}'", operations.size(),
                command.topic());
        return new UpdateTopicConfigsOutcome(command.topic(), operations.size(),
                toConfigProperties(refreshed),
                "Kafka accepted the incremental changes and the returned values were read back from "
                        + "the broker. Deleted overrides now use their inherited effective value.");
    }

    private IncreaseTopicPartitionsOutcome increaseTopicPartitions(Admin admin,
            IncreaseTopicPartitionsCommand command) throws Exception {
        Deadline deadline = Deadline.from(apiTimeout());
        TopicDescription before = requireTopic(
                admin.describeTopics(List.of(command.topic()), describeTopicsOptions()).allTopicNames(),
                command.topic(), deadline);
        int previous = before.partitions().size();
        int requested = command.totalPartitionCount();
        if (requested <= 0) {
            throw invalidRequest("INVALID_PARTITION_COUNT",
                    "The total partition count must be at least 1.");
        }
        if (requested == previous) {
            throw invalidRequest("INVALID_PARTITION_COUNT",
                    "Topic '" + command.topic() + "' already has " + previous
                            + " partition(s); this operation requires an increase.");
        }
        if (requested < previous) {
            throw invalidRequest("INVALID_PARTITION_COUNT",
                    "Kafka partitions cannot be reduced. Topic '" + command.topic() + "' has "
                            + previous + " partition(s), so " + requested
                            + " cannot be set as its new total.");
        }

        CreatePartitionsOptions options = new CreatePartitionsOptions();
        options.timeoutMs(apiTimeoutMs());
        deadline.await(admin.createPartitions(
                Map.of(command.topic(), NewPartitions.increaseTo(requested)), options).all());
        TopicDescription after = requireTopic(
                admin.describeTopics(List.of(command.topic()), describeTopicsOptions()).allTopicNames(),
                command.topic(), deadline);
        int actual = after.partitions().size();
        log.info("Increased topic '{}' from {} to {} partition(s)", command.topic(), previous, actual);
        return new IncreaseTopicPartitionsOutcome(command.topic(), previous, actual,
                "Partition creation cannot be reversed. Producers may observe different per-key "
                        + "distribution after a partition increase.");
    }

    private TopicReassignmentOutcome reassignTopicPartitions(Admin admin,
            ReassignTopicPartitionsCommand command) throws Exception {
        if (command.assignments().isEmpty()) {
            throw invalidRequest("REPLICA_ASSIGNMENTS_REQUIRED",
                    "At least one partition replica assignment is required.");
        }

        Deadline deadline = Deadline.from(apiTimeout());
        KafkaFuture<Map<String, TopicDescription>> descriptionFuture = admin
                .describeTopics(List.of(command.topic()), describeTopicsOptions())
                .allTopicNames();
        DescribeClusterOptions clusterOptions = new DescribeClusterOptions();
        clusterOptions.timeoutMs(apiTimeoutMs());
        KafkaFuture<Collection<Node>> nodesFuture = admin.describeCluster(clusterOptions).nodes();

        TopicDescription description = requireTopic(descriptionFuture, command.topic(), deadline);
        Collection<Node> nodes = deadline.await(nodesFuture);
        Map<Integer, List<Integer>> currentAssignments = description.partitions().stream()
                .collect(Collectors.toMap(
                        TopicPartitionInfo::partition,
                        partition -> brokerIds(partition.replicas())));
        Set<Integer> knownBrokers = nodes.stream().map(Node::id).collect(Collectors.toSet());
        List<TopicReplicaAssignment> targets = validateReplicaAssignments(command,
                currentAssignments, knownBrokers);

        Set<TopicPartition> requestedPartitions = targets.stream()
                .map(target -> new TopicPartition(command.topic(), target.partition()))
                .collect(Collectors.toSet());
        ListPartitionReassignmentsOptions listOptions = new ListPartitionReassignmentsOptions();
        listOptions.timeoutMs(apiTimeoutMs());
        Map<TopicPartition, PartitionReassignment> active = deadline.await(admin
                .listPartitionReassignments(Optional.of(requestedPartitions), listOptions)
                .reassignments());
        if (!active.isEmpty()) {
            String partitions = active.keySet().stream()
                    .map(partition -> Integer.toString(partition.partition()))
                    .sorted()
                    .collect(Collectors.joining(", "));
            throw new MqOperationException("REASSIGNMENT_IN_PROGRESS", HttpStatus.CONFLICT,
                    "Topic '" + command.topic() + "' already has a replica reassignment in progress "
                            + "for partition(s) " + partitions + ".");
        }

        Map<TopicPartition, Optional<NewPartitionReassignment>> requested = new LinkedHashMap<>();
        for (TopicReplicaAssignment target : targets) {
            requested.put(new TopicPartition(command.topic(), target.partition()),
                    Optional.of(new NewPartitionReassignment(target.replicaBrokerIds())));
        }
        AlterPartitionReassignmentsOptions alterOptions =
                new AlterPartitionReassignmentsOptions();
        alterOptions.timeoutMs(apiTimeoutMs());
        deadline.await(admin.alterPartitionReassignments(requested, alterOptions).all());

        Map<TopicPartition, PartitionReassignment> after = deadline.await(admin
                .listPartitionReassignments(Optional.of(requestedPartitions), listOptions)
                .reassignments());
        TopicReassignmentStatus status = after.isEmpty()
                ? TopicReassignmentStatus.COMPLETED
                : TopicReassignmentStatus.IN_PROGRESS;
        String note = status == TopicReassignmentStatus.COMPLETED
                ? "Kafka completed the requested replica move before the progress check."
                : "Kafka accepted the target assignments. " + after.size()
                        + " partition(s) are still being copied; refresh inspection to track completion.";
        log.info("Accepted replica reassignment for {} partition(s) on '{}'; status={}",
                targets.size(), command.topic(), status);
        return new TopicReassignmentOutcome(command.topic(), status, targets, note);
    }

    private List<TopicReplicaAssignment> validateReplicaAssignments(
            ReassignTopicPartitionsCommand command,
            Map<Integer, List<Integer>> currentAssignments,
            Set<Integer> knownBrokers) {
        Map<Integer, TopicReplicaAssignment> unique = new HashMap<>();
        for (TopicReplicaAssignment assignment : command.assignments()) {
            if (!currentAssignments.containsKey(assignment.partition())) {
                throw invalidRequest("INVALID_REPLICA_ASSIGNMENT",
                        "Topic '" + command.topic() + "' has no partition "
                                + assignment.partition() + ".");
            }
            if (unique.put(assignment.partition(), assignment) != null) {
                throw invalidRequest("INVALID_REPLICA_ASSIGNMENT",
                        "Partition " + assignment.partition()
                                + " was supplied more than once.");
            }
            if (assignment.replicaBrokerIds().isEmpty()) {
                throw invalidRequest("INVALID_REPLICA_ASSIGNMENT",
                        "Partition " + assignment.partition()
                                + " must name at least one target broker.");
            }
            if (assignment.replicaBrokerIds().stream().distinct().count()
                    != assignment.replicaBrokerIds().size()) {
                throw invalidRequest("INVALID_REPLICA_ASSIGNMENT",
                        "Partition " + assignment.partition()
                                + " contains a duplicate broker ID.");
            }
            List<Integer> unknown = assignment.replicaBrokerIds().stream()
                    .filter(id -> !knownBrokers.contains(id))
                    .toList();
            if (!unknown.isEmpty()) {
                throw invalidRequest("INVALID_REPLICA_ASSIGNMENT",
                        "Partition " + assignment.partition() + " names broker ID(s) not visible in "
                                + "this cluster: " + unknown + ".");
            }
            if (currentAssignments.get(assignment.partition())
                    .equals(assignment.replicaBrokerIds())) {
                throw invalidRequest("INVALID_REPLICA_ASSIGNMENT",
                        "Partition " + assignment.partition()
                                + " already has that exact replica assignment.");
            }
        }

        List<TopicReplicaAssignment> sorted = unique.values().stream()
                .sorted(Comparator.comparingInt(TopicReplicaAssignment::partition))
                .toList();
        return sorted;
    }

    private TopicPartitionProperties toPartitionProperties(String topic, TopicPartitionInfo info,
            Map<TopicPartition, PartitionReassignment> reassignments) {
        PartitionReassignment reassignment =
                reassignments.get(new TopicPartition(topic, info.partition()));
        return new TopicPartitionProperties(
                info.partition(),
                info.leader() == null || info.leader().isEmpty() ? null : info.leader().id(),
                brokerIds(info.replicas()),
                brokerIds(info.isr()),
                reassignment == null ? List.of() : List.copyOf(reassignment.replicas()),
                reassignment == null ? List.of() : List.copyOf(reassignment.addingReplicas()),
                reassignment == null ? List.of() : List.copyOf(reassignment.removingReplicas()));
    }

    private List<TopicConfigProperty> toConfigProperties(Config config) {
        return config.entries().stream()
                .sorted(Comparator.comparing(ConfigEntry::name))
                .map(entry -> new TopicConfigProperty(
                        entry.name(),
                        entry.isSensitive() ? null : entry.value(),
                        entry.source().name(),
                        entry.isDefault(),
                        entry.isSensitive(),
                        entry.isReadOnly(),
                        entry.source() == ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG,
                        entry.documentation()))
                .toList();
    }

    private TopicDescription requireTopic(
            KafkaFuture<Map<String, TopicDescription>> future, String topic, Deadline deadline)
            throws Exception {
        Map<String, TopicDescription> descriptions = deadline.await(future);
        TopicDescription description = descriptions.get(topic);
        if (description == null) {
            throw new MqOperationException("QUEUE_NOT_FOUND", HttpStatus.NOT_FOUND,
                    "Topic '" + topic + "' was not visible to this user.");
        }
        if (description.partitions().isEmpty()) {
            throw new MqOperationException("QUEUE_NOT_FOUND", HttpStatus.NOT_FOUND,
                    "Topic '" + topic + "' has no partitions visible to this user.");
        }
        return description;
    }

    private Short uniformReplicationFactor(TopicDescription description) {
        Set<Integer> factors = description.partitions().stream()
                .map(partition -> partition.replicas().size())
                .collect(Collectors.toSet());
        if (factors.size() != 1) {
            return null;
        }
        int factor = factors.iterator().next();
        return factor <= 0 || factor > Short.MAX_VALUE ? null : (short) factor;
    }

    private DescribeTopicsOptions describeTopicsOptions() {
        DescribeTopicsOptions options = new DescribeTopicsOptions();
        options.timeoutMs(apiTimeoutMs());
        return options;
    }

    private DescribeConfigsOptions describeConfigOptions() {
        DescribeConfigsOptions options = new DescribeConfigsOptions();
        options.timeoutMs(apiTimeoutMs());
        options.includeDocumentation(true);
        return options;
    }

    private ConfigResource topicResource(String topic) {
        return new ConfigResource(ConfigResource.Type.TOPIC, topic);
    }

    private MqOperationException invalidRequest(String code, String message) {
        return new MqOperationException(code, HttpStatus.BAD_REQUEST, message);
    }

    private static List<Integer> brokerIds(Collection<Node> nodes) {
        return nodes.stream().map(Node::id).toList();
    }

    private <T> T withAdmin(ConnectionProfile profile, String action, AdminOperation<T> operation) {
        Admin admin = clientFactory.admin(profile, passwordResolver.resolve(profile));
        try {
            return operation.run(admin);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw errorTranslator.translate(e, profile, action);
        } catch (MqOperationException e) {
            throw e;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof TopicExistsException) {
                throw new MqOperationException("QUEUE_ALREADY_EXISTS", HttpStatus.CONFLICT,
                        "The requested topic already exists on this cluster.", cause);
            }
            if (cause instanceof InvalidReplicationFactorException) {
                throw new MqOperationException("INVALID_REPLICATION_FACTOR",
                        HttpStatus.BAD_REQUEST, "Kafka cannot satisfy the requested replication "
                                + "factor: " + cause.getMessage(), cause);
            }
            throw errorTranslator.translate(e, profile, action);
        } catch (Exception e) {
            throw errorTranslator.translate(e, profile, action);
        } finally {
            try {
                admin.close(properties.getKafka().getCloseTimeout());
            } catch (RuntimeException e) {
                log.debug("Could not close Kafka admin client after trying to {}", action, e);
            }
        }
    }

    private Duration apiTimeout() {
        return properties.getKafka().getApiTimeout();
    }

    private int apiTimeoutMs() {
        return Math.toIntExact(apiTimeout().toMillis());
    }

    @FunctionalInterface
    private interface AdminOperation<T> {
        T run(Admin admin) throws Exception;
    }

    private static final class Deadline {

        private final long expiresAtNanos;

        private Deadline(long expiresAtNanos) {
            this.expiresAtNanos = expiresAtNanos;
        }

        static Deadline from(Duration duration) {
            return new Deadline(System.nanoTime() + duration.toNanos());
        }

        <T> T await(KafkaFuture<T> future) throws InterruptedException, ExecutionException,
                java.util.concurrent.TimeoutException {
            long remaining = Math.max(1L, expiresAtNanos - System.nanoTime());
            return future.get(remaining, TimeUnit.NANOSECONDS);
        }
    }
}
