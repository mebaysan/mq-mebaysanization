package com.baysansoft.mqmanager.messaging.model;

import java.util.List;

/** The complete ordered target broker list for one topic partition. */
public record TopicReplicaAssignment(int partition, List<Integer> replicaBrokerIds) {

    public TopicReplicaAssignment {
        replicaBrokerIds = List.copyOf(replicaBrokerIds);
    }
}
