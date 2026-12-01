package com.baysansoft.mqmanager.messaging.model;

import java.util.List;

/**
 * A complete named-topic inspection snapshot.
 *
 * @param replicationFactor null when partitions on the topic do not agree on a common factor
 * @param note              a provider-specific caveat distinct from the UI's inspection headline
 */
public record TopicProperties(
        String name,
        boolean internal,
        int partitionCount,
        Short replicationFactor,
        List<TopicBroker> brokers,
        List<TopicPartitionProperties> partitions,
        List<TopicConfigProperty> configs,
        String note) {

    public TopicProperties {
        brokers = List.copyOf(brokers);
        partitions = List.copyOf(partitions);
        configs = List.copyOf(configs);
    }
}
