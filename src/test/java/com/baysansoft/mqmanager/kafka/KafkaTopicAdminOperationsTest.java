package com.baysansoft.mqmanager.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.AlterConfigsOptions;
import org.apache.kafka.clients.admin.AlterConfigsResult;
import org.apache.kafka.clients.admin.AlterPartitionReassignmentsOptions;
import org.apache.kafka.clients.admin.AlterPartitionReassignmentsResult;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.CreatePartitionsOptions;
import org.apache.kafka.clients.admin.CreatePartitionsResult;
import org.apache.kafka.clients.admin.CreateTopicsOptions;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.DeleteTopicsOptions;
import org.apache.kafka.clients.admin.DeleteTopicsResult;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.DescribeConfigsOptions;
import org.apache.kafka.clients.admin.DescribeConfigsResult;
import org.apache.kafka.clients.admin.DescribeTopicsOptions;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.ListPartitionReassignmentsOptions;
import org.apache.kafka.clients.admin.ListPartitionReassignmentsResult;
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
import org.apache.kafka.common.errors.TopicDeletionDisabledException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import com.baysansoft.mqmanager.config.MqManagerProperties;
import com.baysansoft.mqmanager.domain.ConnectionProfile;
import com.baysansoft.mqmanager.domain.Provider;
import com.baysansoft.mqmanager.messaging.model.CopyTopicCommand;
import com.baysansoft.mqmanager.messaging.model.CopyTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.DeleteTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.IncreaseTopicPartitionsCommand;
import com.baysansoft.mqmanager.messaging.model.ReassignTopicPartitionsCommand;
import com.baysansoft.mqmanager.messaging.model.TopicConfigChange;
import com.baysansoft.mqmanager.messaging.model.TopicProperties;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentOutcome;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentStatus;
import com.baysansoft.mqmanager.messaging.model.TopicReplicaAssignment;
import com.baysansoft.mqmanager.messaging.model.UpdateTopicConfigsCommand;
import com.baysansoft.mqmanager.support.KafkaTestFixture;
import com.baysansoft.mqmanager.web.MqOperationException;

class KafkaTopicAdminOperationsTest {

    private static final Node BROKER_1 = new Node(1, "broker-1", 9092, "rack-a");
    private static final Node BROKER_2 = new Node(2, "broker-2", 9092, "rack-b");
    private static final Node BROKER_3 = new Node(3, "broker-3", 9092, "rack-c");

    private Admin admin;
    private KafkaMessagingOperations messaging;
    private ConnectionProfile profile;
    private MqManagerProperties properties;

    @BeforeEach
    void setUp() {
        admin = mock(Admin.class);
        properties = new MqManagerProperties();
        messaging = KafkaTestFixture.operations(KafkaTestFixture.producer(),
                KafkaTestFixture.consumer(), admin, properties);
        profile = KafkaTestFixture.profile();
    }

    @Test
    @DisplayName("only Kafka declares the topic administration capability")
    void onlyKafkaSupportsTopicAdministration() {
        assertThat(Provider.KAFKA.supportsTopicAdministration()).isTrue();
        assertThat(Provider.ACTIVE_MQ.supportsTopicAdministration()).isFalse();
        assertThat(Provider.ARTEMIS.supportsTopicAdministration()).isFalse();
        assertThat(Provider.IBM_MQ.supportsTopicAdministration()).isFalse();
    }

    @Test
    @DisplayName("deletion sends exactly one named topic with the configured request timeout")
    void deletesTheNamedTopicAndReportsAcceptance() {
        DeleteTopicsResult result = mock(DeleteTopicsResult.class);
        when(result.all()).thenReturn(KafkaFuture.completedFuture(null));
        when(admin.deleteTopics(anyCollection(), any(DeleteTopicsOptions.class))).thenReturn(result);

        DeleteTopicOutcome outcome = messaging.deleteTopic(profile, "orders.eu.v2");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> topics = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<DeleteTopicsOptions> options = ArgumentCaptor.forClass(
                DeleteTopicsOptions.class);
        verify(admin).deleteTopics(topics.capture(), options.capture());
        assertThat(topics.getValue()).containsExactly("orders.eu.v2");
        assertThat(options.getValue().timeoutMs()).isEqualTo(
                Math.toIntExact(properties.getKafka().getApiTimeout().toMillis()));
        assertThat(outcome.topic()).isEqualTo("orders.eu.v2");
        assertThat(outcome.note()).contains("accepted", "briefly");
        verify(admin).close(any(Duration.class));
    }

    @Test
    @DisplayName("a broker policy refusal is translated and the admin client still closes")
    void disabledDeletionIsTranslatedAndClosesTheClient() throws Exception {
        DeleteTopicsResult result = mock(DeleteTopicsResult.class);
        @SuppressWarnings("unchecked")
        KafkaFuture<Void> future = mock(KafkaFuture.class);
        when(future.get(anyLong(), any())).thenThrow(
                new ExecutionException(new TopicDeletionDisabledException(
                        "Topic deletion is disabled")));
        when(result.all()).thenReturn(future);
        when(admin.deleteTopics(anyCollection(), any(DeleteTopicsOptions.class))).thenReturn(result);

        assertThatThrownBy(() -> messaging.deleteTopic(profile, "orders"))
                .isInstanceOfSatisfying(MqOperationException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("TOPIC_DELETION_DISABLED");
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
        verify(admin).close(any(Duration.class));
    }

    @Test
    @DisplayName("inspection combines topology, effective config metadata and active reassignments")
    void inspectionCombinesTheAdminAnswers() {
        describeTopics(topic(
                partition(0, BROKER_1, BROKER_1, BROKER_2),
                partition(1, BROKER_2, BROKER_2, BROKER_1)));
        describeConfigs(config(
                config("retention.ms", "604800000", ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG,
                        false, false),
                config("secret.config", "broker-only", ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG,
                        true, false),
                config("cleanup.policy", "delete", ConfigEntry.ConfigSource.DEFAULT_CONFIG,
                        false, false)));
        describeCluster(BROKER_1, BROKER_2);
        listReassignments(Map.of(new TopicPartition("orders", 0),
                new PartitionReassignment(List.of(3, 2), List.of(3), List.of(1))));

        TopicProperties properties = messaging.inspectTopic(profile, "orders");

        assertThat(properties.name()).isEqualTo("orders");
        assertThat(properties.partitionCount()).isEqualTo(2);
        assertThat(properties.replicationFactor()).isEqualTo((short) 2);
        assertThat(properties.brokers()).extracting("id").containsExactly(1, 2);
        assertThat(properties.configs())
                .filteredOn(property -> property.name().equals("retention.ms"))
                .singleElement()
                .satisfies(property -> {
                    assertThat(property.value()).isEqualTo("604800000");
                    assertThat(property.source()).isEqualTo("DYNAMIC_TOPIC_CONFIG");
                    assertThat(property.dynamicTopicOverride()).isTrue();
                });
        assertThat(properties.configs())
                .filteredOn(property -> property.name().equals("secret.config"))
                .singleElement()
                .satisfies(property -> {
                    assertThat(property.value()).isNull();
                    assertThat(property.sensitive()).isTrue();
                });
        assertThat(properties.partitions()).filteredOn(
                partition -> partition.partition() == 0).singleElement()
                .satisfies(partition -> {
                    assertThat(partition.targetReplicaBrokerIds()).containsExactly(3, 2);
                    assertThat(partition.addingReplicaBrokerIds()).containsExactly(3);
                    assertThat(partition.removingReplicaBrokerIds()).containsExactly(1);
                    assertThat(partition.reassignmentInProgress()).isTrue();
                });
        verify(admin).close(any(Duration.class));
    }

    @Test
    @DisplayName("copy carries explicit topic overrides but never freezes inherited broker defaults")
    void copyUsesOnlyExplicitOverrides() {
        describeTopics(topic(
                partition(0, BROKER_1, BROKER_1, BROKER_2),
                partition(1, BROKER_2, BROKER_2, BROKER_1)));
        describeConfigs(config(
                config("retention.ms", "604800000", ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG,
                        false, false),
                config("cleanup.policy", "delete", ConfigEntry.ConfigSource.DEFAULT_CONFIG,
                        false, false)));
        CreateTopicsResult create = mock(CreateTopicsResult.class);
        when(admin.createTopics(anyCollection(), any(CreateTopicsOptions.class))).thenReturn(create);
        when(create.all()).thenReturn(KafkaFuture.completedFuture(null));

        CopyTopicOutcome outcome = messaging.copyTopic(profile,
                new CopyTopicCommand("orders", "orders-copy"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<NewTopic>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(admin).createTopics(captor.capture(), any(CreateTopicsOptions.class));
        NewTopic copied = captor.getValue().iterator().next();
        assertThat(copied.name()).isEqualTo("orders-copy");
        assertThat(copied.numPartitions()).isEqualTo(2);
        assertThat(copied.replicationFactor()).isEqualTo((short) 2);
        assertThat(copied.configs())
                .containsOnlyKeys("retention.ms")
                .containsEntry("retention.ms", "604800000");
        assertThat(outcome.copiedConfigNames()).containsExactly("retention.ms");
        assertThat(outcome.note()).contains("replica placement");
    }

    @Test
    @DisplayName("copy refuses a masked sensitive override before creating an incomplete topic")
    void copyRefusesSensitiveOverrideBeforeCreate() {
        describeTopics(topic(
                partition(0, BROKER_1, BROKER_1, BROKER_2)));
        describeConfigs(config(
                config("secret.config", "hidden", ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG,
                        true, false)));

        assertThatThrownBy(() -> messaging.copyTopic(profile,
                new CopyTopicCommand("orders", "orders-copy")))
                .isInstanceOfSatisfying(MqOperationException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("TOPIC_COPY_SENSITIVE_CONFIG");
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
        verify(admin, never()).createTopics(anyCollection(), any(CreateTopicsOptions.class));
    }

    @Test
    @DisplayName("copy refuses mixed replication factors rather than silently choosing one")
    void copyRefusesInconsistentReplicationFactors() {
        describeTopics(topic(
                partition(0, BROKER_1, BROKER_1, BROKER_2),
                partition(1, BROKER_2, BROKER_2)));
        describeConfigs(config());

        assertThatThrownBy(() -> messaging.copyTopic(profile,
                new CopyTopicCommand("orders", "orders-copy")))
                .isInstanceOfSatisfying(MqOperationException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("TOPIC_COPY_NOT_SUPPORTED");
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
        verify(admin, never()).createTopics(anyCollection(), any(CreateTopicsOptions.class));
    }

    @Test
    @DisplayName("config update uses incremental SET and DELETE operations and returns refreshed values")
    void updatesConfigsIncrementallyAndReadsThemBack() {
        DescribeConfigsResult before = mock(DescribeConfigsResult.class);
        when(before.all()).thenReturn(KafkaFuture.completedFuture(Map.of(topicResource(), config(
                config("retention.ms", "old", ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG,
                        false, false),
                config("cleanup.policy", "compact",
                        ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG, false, false)))));
        DescribeConfigsResult after = mock(DescribeConfigsResult.class);
        when(after.all()).thenReturn(KafkaFuture.completedFuture(Map.of(topicResource(), config(
                config("retention.ms", "new", ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG,
                        false, false),
                config("cleanup.policy", "delete", ConfigEntry.ConfigSource.DEFAULT_CONFIG,
                        false, false)))));
        when(admin.describeConfigs(anyCollection(), any(DescribeConfigsOptions.class)))
                .thenReturn(before, after);
        AlterConfigsResult alter = mock(AlterConfigsResult.class);
        when(alter.all()).thenReturn(KafkaFuture.completedFuture(null));
        when(admin.incrementalAlterConfigs(anyMap(), any(AlterConfigsOptions.class)))
                .thenReturn(alter);

        messaging.updateTopicConfigs(profile, new UpdateTopicConfigsCommand("orders", List.of(
                new TopicConfigChange("retention.ms", "new", TopicConfigChange.Operation.SET),
                new TopicConfigChange("cleanup.policy", null, TopicConfigChange.Operation.DELETE))));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<ConfigResource, Collection<AlterConfigOp>>> captor =
                ArgumentCaptor.forClass(Map.class);
        verify(admin).incrementalAlterConfigs(captor.capture(), any(AlterConfigsOptions.class));
        Collection<AlterConfigOp> operations = captor.getValue().get(topicResource());
        assertThat(operations).extracting(AlterConfigOp::opType)
                .containsExactly(AlterConfigOp.OpType.SET, AlterConfigOp.OpType.DELETE);
        assertThat(operations).extracting(operation -> operation.configEntry().name())
                .containsExactly("retention.ms", "cleanup.policy");
    }

    @Test
    @DisplayName("resetting an inherited config is rejected instead of reporting a no-op as a change")
    void refusesToDeleteAValueThatIsAlreadyInherited() {
        describeConfigs(config(
                config("cleanup.policy", "delete", ConfigEntry.ConfigSource.DEFAULT_CONFIG,
                        false, false)));

        assertThatThrownBy(() -> messaging.updateTopicConfigs(profile,
                new UpdateTopicConfigsCommand("orders", List.of(
                        new TopicConfigChange("cleanup.policy", null,
                                TopicConfigChange.Operation.DELETE)))))
                .isInstanceOfSatisfying(MqOperationException.class, error ->
                        assertThat(error.getCode()).isEqualTo("TOPIC_CONFIG_NOT_OVERRIDDEN"));
        verify(admin, never()).incrementalAlterConfigs(anyMap(), any(AlterConfigsOptions.class));
    }

    @Test
    @DisplayName("partition increase returns the count read back from Kafka")
    void increasesPartitionsAndReadsBackTheCount() {
        describeTopicSequence(
                topic(partition(0, BROKER_1, BROKER_1)),
                topic(
                        partition(0, BROKER_1, BROKER_1),
                        partition(1, BROKER_1, BROKER_1),
                        partition(2, BROKER_1, BROKER_1)));
        CreatePartitionsResult result = mock(CreatePartitionsResult.class);
        when(result.all()).thenReturn(KafkaFuture.completedFuture(null));
        when(admin.createPartitions(anyMap(), any(CreatePartitionsOptions.class)))
                .thenReturn(result);

        var outcome = messaging.increaseTopicPartitions(profile,
                new IncreaseTopicPartitionsCommand("orders", 3));

        assertThat(outcome.previousPartitionCount()).isEqualTo(1);
        assertThat(outcome.partitionCount()).isEqualTo(3);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, NewPartitions>> captor = ArgumentCaptor.forClass(Map.class);
        verify(admin).createPartitions(captor.capture(), any(CreatePartitionsOptions.class));
        assertThat(captor.getValue().get("orders").totalCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("a partition decrease is rejected before Kafka sees the request")
    void rejectsPartitionDecrease() {
        describeTopics(topic(
                partition(0, BROKER_1, BROKER_1),
                partition(1, BROKER_1, BROKER_1)));

        assertThatThrownBy(() -> messaging.increaseTopicPartitions(profile,
                new IncreaseTopicPartitionsCommand("orders", 1)))
                .isInstanceOfSatisfying(MqOperationException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("INVALID_PARTITION_COUNT");
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
        verify(admin, never()).createPartitions(anyMap(), any(CreatePartitionsOptions.class));
    }

    @Test
    @DisplayName("replica reassignment returns an in-progress state rather than claiming completion")
    void replicaReassignmentReportsProgress() {
        describeTopics(topic(
                partition(0, BROKER_1, BROKER_1, BROKER_2),
                partition(1, BROKER_2, BROKER_2, BROKER_1)));
        describeCluster(BROKER_1, BROKER_2, BROKER_3);
        listReassignmentSequence(Map.of(), Map.of(new TopicPartition("orders", 0),
                new PartitionReassignment(List.of(2, 3), List.of(3), List.of(1))));
        AlterPartitionReassignmentsResult alter = mock(AlterPartitionReassignmentsResult.class);
        when(alter.all()).thenReturn(KafkaFuture.completedFuture(null));
        when(admin.alterPartitionReassignments(anyMap(),
                any(AlterPartitionReassignmentsOptions.class))).thenReturn(alter);

        TopicReassignmentOutcome outcome = messaging.reassignTopicPartitions(profile,
                new ReassignTopicPartitionsCommand("orders", List.of(
                        new TopicReplicaAssignment(0, List.of(2, 3)))));

        assertThat(outcome.status()).isEqualTo(TopicReassignmentStatus.IN_PROGRESS);
        assertThat(outcome.note()).contains("still being copied");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<TopicPartition, Optional<NewPartitionReassignment>>> captor =
                ArgumentCaptor.forClass(Map.class);
        verify(admin).alterPartitionReassignments(captor.capture(),
                any(AlterPartitionReassignmentsOptions.class));
        assertThat(captor.getValue().get(new TopicPartition("orders", 0)).orElseThrow()
                .targetReplicas()).containsExactly(2, 3);
    }

    @Test
    @DisplayName("an unknown reassignment broker is rejected before submission")
    void rejectsUnknownReassignmentBroker() {
        describeTopics(topic(
                partition(0, BROKER_1, BROKER_1)));
        describeCluster(BROKER_1);

        assertThatThrownBy(() -> messaging.reassignTopicPartitions(profile,
                new ReassignTopicPartitionsCommand("orders", List.of(
                        new TopicReplicaAssignment(0, List.of(99))))))
                .isInstanceOfSatisfying(MqOperationException.class, error ->
                        assertThat(error.getCode()).isEqualTo("INVALID_REPLICA_ASSIGNMENT"));
        verify(admin, never()).listPartitionReassignments(
                any(Optional.class), any(ListPartitionReassignmentsOptions.class));
        verify(admin, never()).alterPartitionReassignments(anyMap(),
                any(AlterPartitionReassignmentsOptions.class));
    }

    @Test
    @DisplayName("an unchanged explicit reassignment is rejected as a no-op")
    void rejectsUnchangedReassignment() {
        describeTopics(topic(partition(0, BROKER_1, BROKER_1, BROKER_2)));
        describeCluster(BROKER_1, BROKER_2);

        assertThatThrownBy(() -> messaging.reassignTopicPartitions(profile,
                new ReassignTopicPartitionsCommand("orders", List.of(
                        new TopicReplicaAssignment(0, List.of(1, 2))))))
                .isInstanceOfSatisfying(MqOperationException.class, error ->
                        assertThat(error.getCode()).isEqualTo("INVALID_REPLICA_ASSIGNMENT"));
        verify(admin, never()).alterPartitionReassignments(anyMap(),
                any(AlterPartitionReassignmentsOptions.class));
    }

    private void describeTopics(TopicDescription description) {
        DescribeTopicsResult result = mock(DescribeTopicsResult.class);
        when(result.allTopicNames()).thenReturn(
                KafkaFuture.completedFuture(Map.of(description.name(), description)));
        when(admin.describeTopics(anyCollection(), any(DescribeTopicsOptions.class)))
                .thenReturn(result);
    }

    private void describeTopicSequence(TopicDescription... descriptions) {
        DescribeTopicsResult[] results = new DescribeTopicsResult[descriptions.length];
        for (int index = 0; index < descriptions.length; index++) {
            results[index] = mock(DescribeTopicsResult.class);
            when(results[index].allTopicNames()).thenReturn(KafkaFuture.completedFuture(
                    Map.of(descriptions[index].name(), descriptions[index])));
        }
        when(admin.describeTopics(anyCollection(), any(DescribeTopicsOptions.class)))
                .thenReturn(results[0], java.util.Arrays.copyOfRange(results, 1, results.length));
    }

    private void describeConfigs(Config config) {
        DescribeConfigsResult result = mock(DescribeConfigsResult.class);
        when(result.all()).thenReturn(KafkaFuture.completedFuture(Map.of(topicResource(), config)));
        when(admin.describeConfigs(anyCollection(), any(DescribeConfigsOptions.class)))
                .thenReturn(result);
    }

    private void describeCluster(Node... nodes) {
        DescribeClusterResult result = mock(DescribeClusterResult.class);
        when(result.nodes()).thenReturn(KafkaFuture.completedFuture(List.of(nodes)));
        when(admin.describeCluster(any(DescribeClusterOptions.class))).thenReturn(result);
    }

    @SuppressWarnings("unchecked")
    private void listReassignments(Map<TopicPartition, PartitionReassignment> reassignments) {
        ListPartitionReassignmentsResult result = mock(ListPartitionReassignmentsResult.class);
        when(result.reassignments()).thenReturn(KafkaFuture.completedFuture(reassignments));
        when(admin.listPartitionReassignments(any(Optional.class),
                any(ListPartitionReassignmentsOptions.class))).thenReturn(result);
    }

    @SuppressWarnings("unchecked")
    private void listReassignmentSequence(
            Map<TopicPartition, PartitionReassignment> first,
            Map<TopicPartition, PartitionReassignment> second) {
        ListPartitionReassignmentsResult firstResult =
                mock(ListPartitionReassignmentsResult.class);
        ListPartitionReassignmentsResult secondResult =
                mock(ListPartitionReassignmentsResult.class);
        when(firstResult.reassignments()).thenReturn(KafkaFuture.completedFuture(first));
        when(secondResult.reassignments()).thenReturn(KafkaFuture.completedFuture(second));
        when(admin.listPartitionReassignments(any(Optional.class),
                any(ListPartitionReassignmentsOptions.class)))
                .thenReturn(firstResult, secondResult);
    }

    private static TopicDescription topic(TopicPartitionInfo... partitions) {
        return new TopicDescription("orders", false, List.of(partitions));
    }

    private static TopicPartitionInfo partition(int id, Node leader, Node... replicas) {
        List<Node> replicaList = List.of(replicas);
        return new TopicPartitionInfo(id, leader, replicaList, replicaList);
    }

    private static Config config(ConfigEntry... entries) {
        return new Config(List.of(entries));
    }

    private static ConfigEntry config(String name, String value,
            ConfigEntry.ConfigSource source, boolean sensitive, boolean readOnly) {
        return new ConfigEntry(name, value, source, sensitive, readOnly, List.of(),
                ConfigEntry.ConfigType.STRING, "Description of " + name + ".");
    }

    private static ConfigResource topicResource() {
        return new ConfigResource(ConfigResource.Type.TOPIC, "orders");
    }
}
