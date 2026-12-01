package com.baysansoft.mqmanager.messaging.model;

import java.util.List;
import java.util.Objects;

/** An incremental, partial config update for one topic. */
public record UpdateTopicConfigsCommand(String topic, List<TopicConfigChange> changes) {

    public UpdateTopicConfigsCommand {
        Objects.requireNonNull(topic, "topic");
        changes = List.copyOf(changes);
    }
}
