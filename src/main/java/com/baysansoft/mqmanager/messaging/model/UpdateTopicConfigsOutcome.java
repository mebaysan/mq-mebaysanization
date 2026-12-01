package com.baysansoft.mqmanager.messaging.model;

import java.util.List;

/** The refreshed effective config state after Kafka accepted an incremental alteration. */
public record UpdateTopicConfigsOutcome(
        String topic,
        int changedConfigCount,
        List<TopicConfigProperty> configs,
        String note) {

    public UpdateTopicConfigsOutcome {
        configs = List.copyOf(configs);
    }
}
