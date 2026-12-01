package com.baysansoft.mqmanager.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.baysansoft.mqmanager.messaging.MessagingOperations;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentOutcome;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentStatus;
import com.baysansoft.mqmanager.service.ConnectionProfileService;
import com.baysansoft.mqmanager.web.dto.TopicRequests.CopyTopicRequest;
import com.baysansoft.mqmanager.web.dto.TopicRequests.IncreaseTopicPartitionsRequest;
import com.baysansoft.mqmanager.web.dto.TopicRequests.ReassignTopicPartitionsRequest;
import com.baysansoft.mqmanager.web.dto.TopicRequests.UpdateTopicConfigsRequest;
import com.baysansoft.mqmanager.web.dto.TopicResponses.CopyTopicResponse;
import com.baysansoft.mqmanager.web.dto.TopicResponses.DeleteTopicResponse;
import com.baysansoft.mqmanager.web.dto.TopicResponses.IncreaseTopicPartitionsResponse;
import com.baysansoft.mqmanager.web.dto.TopicResponses.ReassignTopicPartitionsResponse;
import com.baysansoft.mqmanager.web.dto.TopicResponses.TopicPropertiesResponse;
import com.baysansoft.mqmanager.web.dto.TopicResponses.UpdateTopicConfigsResponse;

import jakarta.validation.Valid;

/**
 * Kafka topic administration for a saved connection.
 *
 * <p>Topic names stay in query parameters or JSON bodies. They are never path segments: dotted topic
 * names are ordinary and would otherwise be captured by the SPA fallback as static files.
 */
@RestController
@RequestMapping("/api/connections/{id}/topics")
public class TopicController {

    private final ConnectionProfileService profiles;
    private final MessagingOperations messaging;

    public TopicController(ConnectionProfileService profiles, MessagingOperations messaging) {
        this.profiles = profiles;
        this.messaging = messaging;
    }

    @GetMapping("/properties")
    public TopicPropertiesResponse properties(@PathVariable Long id,
            @RequestParam String topicName) {
        return TopicPropertiesResponse.from(
                messaging.inspectTopic(profiles.require(id), requireTopicName(topicName)));
    }

    @PostMapping("/copy")
    public ResponseEntity<CopyTopicResponse> copy(@PathVariable Long id,
            @Valid @RequestBody CopyTopicRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                CopyTopicResponse.from(messaging.copyTopic(profiles.require(id),
                        request.toCommand())));
    }

    @DeleteMapping
    public ResponseEntity<DeleteTopicResponse> delete(@PathVariable Long id,
            @RequestParam String topicName) {
        String topic = requireTopicName(topicName);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
                DeleteTopicResponse.from(messaging.deleteTopic(profiles.require(id), topic)));
    }

    @PutMapping("/configs")
    public UpdateTopicConfigsResponse updateConfigs(@PathVariable Long id,
            @RequestParam String topicName,
            @Valid @RequestBody UpdateTopicConfigsRequest request) {
        String topic = requireTopicName(topicName);
        return UpdateTopicConfigsResponse.from(
                messaging.updateTopicConfigs(profiles.require(id), request.toCommand(topic)));
    }

    @PostMapping("/partitions")
    public IncreaseTopicPartitionsResponse increasePartitions(@PathVariable Long id,
            @RequestParam String topicName,
            @Valid @RequestBody IncreaseTopicPartitionsRequest request) {
        String topic = requireTopicName(topicName);
        return IncreaseTopicPartitionsResponse.from(
                messaging.increaseTopicPartitions(profiles.require(id), request.toCommand(topic)));
    }

    @PutMapping("/reassignments")
    public ResponseEntity<ReassignTopicPartitionsResponse> reassign(@PathVariable Long id,
            @RequestParam String topicName,
            @Valid @RequestBody ReassignTopicPartitionsRequest request) {
        String topic = requireTopicName(topicName);
        TopicReassignmentOutcome outcome = messaging.reassignTopicPartitions(
                profiles.require(id), request.toCommand(topic));
        HttpStatus status = outcome.status() == TopicReassignmentStatus.COMPLETED
                ? HttpStatus.OK
                : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(ReassignTopicPartitionsResponse.from(outcome));
    }

    private static String requireTopicName(String topicName) {
        if (topicName == null || topicName.isBlank()) {
            throw new IllegalArgumentException("A topic name is required.");
        }
        return topicName.trim();
    }
}
