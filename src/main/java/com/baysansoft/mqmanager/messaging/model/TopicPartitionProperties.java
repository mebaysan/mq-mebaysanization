package com.baysansoft.mqmanager.messaging.model;

import java.util.List;

/** Current replica topology for one topic partition and any in-flight target assignment. */
public record TopicPartitionProperties(
        int partition,
        Integer leaderBrokerId,
        List<Integer> replicaBrokerIds,
        List<Integer> inSyncReplicaBrokerIds,
        List<Integer> targetReplicaBrokerIds,
        List<Integer> addingReplicaBrokerIds,
        List<Integer> removingReplicaBrokerIds) {

    public TopicPartitionProperties {
        replicaBrokerIds = List.copyOf(replicaBrokerIds);
        inSyncReplicaBrokerIds = List.copyOf(inSyncReplicaBrokerIds);
        targetReplicaBrokerIds = targetReplicaBrokerIds == null
                ? List.of()
                : List.copyOf(targetReplicaBrokerIds);
        addingReplicaBrokerIds = addingReplicaBrokerIds == null
                ? List.of()
                : List.copyOf(addingReplicaBrokerIds);
        removingReplicaBrokerIds = removingReplicaBrokerIds == null
                ? List.of()
                : List.copyOf(removingReplicaBrokerIds);
    }

    public boolean reassignmentInProgress() {
        return !targetReplicaBrokerIds.isEmpty();
    }
}
