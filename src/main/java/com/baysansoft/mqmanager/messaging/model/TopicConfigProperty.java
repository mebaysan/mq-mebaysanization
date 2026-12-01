package com.baysansoft.mqmanager.messaging.model;

/**
 * An effective topic config as reported by Kafka, plus the metadata needed to edit it honestly.
 *
 * <p>Sensitive values are represented by {@code value == null} and {@code sensitive == true}. They
 * are never copied into another log message or another topic because Kafka deliberately withheld the
 * original bytes from this admin response.
 */
public record TopicConfigProperty(
        String name,
        String value,
        String source,
        boolean defaultValue,
        boolean sensitive,
        boolean readOnly,
        boolean dynamicTopicOverride,
        String documentation) {
}
