package com.baysansoft.mqmanager.messaging.model;

import java.util.List;

/** The logical properties actually copied when creating one topic from another. */
public record CopyTopicOutcome(
        String sourceTopic,
        String name,
        int partitions,
        short replicationFactor,
        List<String> copiedConfigNames,
        String note) {

    public CopyTopicOutcome {
        copiedConfigNames = List.copyOf(copiedConfigNames);
    }
}
