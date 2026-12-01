package com.baysansoft.mqmanager.messaging.model;

import java.util.Objects;

/**
 * One incremental topic configuration alteration. DELETE means remove the topic override and inherit
 * the next applicable broker/default value.
 */
public record TopicConfigChange(String name, String value, Operation operation) {

    public enum Operation {
        SET,
        DELETE
    }

    public TopicConfigChange {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(operation, "operation");
        if (operation == Operation.SET && value == null) {
            throw new IllegalArgumentException("SET requires a value");
        }
        if (operation == Operation.DELETE && value != null) {
            throw new IllegalArgumentException("DELETE cannot carry a value");
        }
    }
}
