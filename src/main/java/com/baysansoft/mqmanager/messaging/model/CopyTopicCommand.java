package com.baysansoft.mqmanager.messaging.model;

import java.util.Objects;

/** A request to create a topic from another topic's observed logical properties. */
public record CopyTopicCommand(String sourceTopic, String name) {

    public CopyTopicCommand {
        Objects.requireNonNull(sourceTopic, "sourceTopic");
        Objects.requireNonNull(name, "name");
    }
}
