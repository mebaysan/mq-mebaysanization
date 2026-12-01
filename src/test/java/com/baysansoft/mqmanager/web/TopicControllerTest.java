package com.baysansoft.mqmanager.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.baysansoft.mqmanager.domain.ConnectionProfile;
import com.baysansoft.mqmanager.domain.Provider;
import com.baysansoft.mqmanager.messaging.MessagingOperations;
import com.baysansoft.mqmanager.messaging.model.CopyTopicCommand;
import com.baysansoft.mqmanager.messaging.model.CopyTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.DeleteTopicOutcome;
import com.baysansoft.mqmanager.messaging.model.IncreaseTopicPartitionsCommand;
import com.baysansoft.mqmanager.messaging.model.IncreaseTopicPartitionsOutcome;
import com.baysansoft.mqmanager.messaging.model.TopicConfigProperty;
import com.baysansoft.mqmanager.messaging.model.TopicProperties;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentOutcome;
import com.baysansoft.mqmanager.messaging.model.TopicReassignmentStatus;
import com.baysansoft.mqmanager.messaging.model.TopicReplicaAssignment;
import com.baysansoft.mqmanager.messaging.model.UpdateTopicConfigsCommand;
import com.baysansoft.mqmanager.messaging.model.UpdateTopicConfigsOutcome;
import com.baysansoft.mqmanager.service.ConnectionProfileService;

@WebMvcTest(controllers = TopicController.class)
class TopicControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConnectionProfileService profiles;

    @MockitoBean
    private MessagingOperations messaging;

    @BeforeEach
    void connectionExists() {
        ConnectionProfile profile = new ConnectionProfile();
        profile.setId(1L);
        profile.setName("kafka");
        profile.setProvider(Provider.KAFKA);
        when(profiles.require(1L)).thenReturn(profile);
    }

    @Test
    @DisplayName("inspection accepts a dotted topic name as a query parameter")
    void inspectsDottedTopicName() throws Exception {
        when(messaging.inspectTopic(any(), any())).thenReturn(new TopicProperties(
                "orders.eu.v2", false, 3, (short) 2, List.of(), List.of(), List.of(),
                "a note"));

        mockMvc.perform(get("/api/connections/1/topics/properties")
                        .param("topicName", " orders.eu.v2 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("orders.eu.v2"))
                .andExpect(jsonPath("$.partitionCount").value(3))
                .andExpect(jsonPath("$.replicationFactor").value(2))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Inspected topic orders.eu.v2")))
                .andExpect(jsonPath("$.reassignmentInProgress").value(false));

        verify(messaging).inspectTopic(any(), org.mockito.ArgumentMatchers.eq("orders.eu.v2"));
    }

    @Test
    @DisplayName("copy is a 201 and trims the source and target names")
    void copiesTopic() throws Exception {
        when(messaging.copyTopic(any(), any())).thenReturn(new CopyTopicOutcome(
                "orders", "orders-copy", 6, (short) 3, List.of("retention.ms"), "a note"));

        mockMvc.perform(post("/api/connections/1/topics/copy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sourceTopic":" orders ","name":" orders-copy "}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceTopic").value("orders"))
                .andExpect(jsonPath("$.copiedConfigNames[0]").value("retention.ms"))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Copied topic orders")));

        ArgumentCaptor<CopyTopicCommand> command = ArgumentCaptor.forClass(CopyTopicCommand.class);
        verify(messaging).copyTopic(any(), command.capture());
        org.assertj.core.api.Assertions.assertThat(command.getValue())
                .extracting(CopyTopicCommand::sourceTopic, CopyTopicCommand::name)
                .containsExactly("orders", "orders-copy");
    }

    @Test
    @DisplayName("topic deletion is 202 and trims a dotted topic name")
    void deletesTopicAfterAcceptance() throws Exception {
        when(messaging.deleteTopic(any(), any())).thenReturn(
                new DeleteTopicOutcome("orders.eu.v2", "an asynchronous note"));

        mockMvc.perform(delete("/api/connections/1/topics")
                        .param("topicName", " orders.eu.v2 "))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.topic").value("orders.eu.v2"))
                .andExpect(jsonPath("$.message").value(
                        "Kafka accepted the deletion request for topic orders.eu.v2."))
                .andExpect(jsonPath("$.note").value("an asynchronous note"));

        verify(messaging).deleteTopic(any(),
                org.mockito.ArgumentMatchers.eq("orders.eu.v2"));
    }

    @Test
    @DisplayName("a blank deletion name fails before the broker messaging layer is called")
    void blankDeleteNameIsRejected() throws Exception {
        mockMvc.perform(delete("/api/connections/1/topics").param("topicName", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(messaging);
    }

    @Test
    @DisplayName("topic deletion on a non-Kafka provider surfaces the 501 refusal unchanged")
    void providerDeleteRefusalIsNotImplemented() throws Exception {
        when(messaging.deleteTopic(any(), any())).thenThrow(new MqOperationException(
                "OPERATION_NOT_SUPPORTED", HttpStatus.NOT_IMPLEMENTED,
                "Topic administration is Kafka-only."));

        mockMvc.perform(delete("/api/connections/1/topics").param("topicName", "orders"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.code").value("OPERATION_NOT_SUPPORTED"));
    }

    @Test
    @DisplayName("duplicate config keys fail validation before a broker call")
    void duplicateConfigKeysAreRejected() throws Exception {
        mockMvc.perform(put("/api/connections/1/topics/configs")
                        .param("topicName", "orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"changes":[
                                  {"name":"cleanup.policy","value":"compact","operation":"SET"},
                                  {"name":" cleanup.policy ","value":"delete","operation":"SET"}
                                ]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(messaging);
    }

    @Test
    @DisplayName("config changes reach the messaging layer as typed SET and DELETE operations")
    void passesConfigChangesThrough() throws Exception {
        when(messaging.updateTopicConfigs(any(), any())).thenReturn(new UpdateTopicConfigsOutcome(
                "orders", 2,
                List.of(new TopicConfigProperty("retention.ms", "1000",
                        "DYNAMIC_TOPIC_CONFIG", false, false, false, true, null)),
                "a note"));

        mockMvc.perform(put("/api/connections/1/topics/configs")
                        .param("topicName", "orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"changes":[
                                  {"name":"retention.ms","value":"1000","operation":"SET"},
                                  {"name":"cleanup.policy","operation":"DELETE"}
                                ]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changedConfigCount").value(2));

        ArgumentCaptor<UpdateTopicConfigsCommand> command =
                ArgumentCaptor.forClass(UpdateTopicConfigsCommand.class);
        verify(messaging).updateTopicConfigs(any(), command.capture());
        org.assertj.core.api.Assertions.assertThat(command.getValue().changes())
                .extracting(change -> change.operation().name())
                .containsExactly("SET", "DELETE");
    }

    @Test
    @DisplayName("DELETE cannot carry a value and SET cannot omit one")
    void configValueShapeIsValidated() throws Exception {
        mockMvc.perform(put("/api/connections/1/topics/configs")
                        .param("topicName", "orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"changes":[{"name":"cleanup.policy","value":"delete","operation":"DELETE"}]}
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/connections/1/topics/configs")
                        .param("topicName", "orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"changes":[{"name":"retention.ms","operation":"SET"}]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("partition increases return the count read back from the broker")
    void increasesPartitions() throws Exception {
        when(messaging.increaseTopicPartitions(any(), any()))
                .thenReturn(new IncreaseTopicPartitionsOutcome("orders", 3, 6, "a note"));

        mockMvc.perform(post("/api/connections/1/topics/partitions")
                        .param("topicName", "orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"totalPartitionCount\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previousPartitionCount").value(3))
                .andExpect(jsonPath("$.partitionCount").value(6));

        ArgumentCaptor<IncreaseTopicPartitionsCommand> command =
                ArgumentCaptor.forClass(IncreaseTopicPartitionsCommand.class);
        verify(messaging).increaseTopicPartitions(any(), command.capture());
        org.assertj.core.api.Assertions.assertThat(command.getValue().totalPartitionCount())
                .isEqualTo(6);
    }

    @Test
    @DisplayName("an in-progress reassignment is 202, not a completed 200")
    void inProgressReassignmentIsAccepted() throws Exception {
        TopicReplicaAssignment target = new TopicReplicaAssignment(0, List.of(2, 3));
        when(messaging.reassignTopicPartitions(any(), any())).thenReturn(
                new TopicReassignmentOutcome("orders", TopicReassignmentStatus.IN_PROGRESS,
                        List.of(target), "still moving"));

        mockMvc.perform(put("/api/connections/1/topics/reassignments")
                        .param("topicName", "orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assignments":[{"partition":0,"replicaBrokerIds":[2,3]}]}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.targetAssignments[0].replicaBrokerIds[1]").value(3));
    }

    @Test
    @DisplayName("a completed reassignment is 200")
    void completedReassignmentIsOk() throws Exception {
        when(messaging.reassignTopicPartitions(any(), any())).thenReturn(
                new TopicReassignmentOutcome("orders", TopicReassignmentStatus.COMPLETED,
                        List.of(new TopicReplicaAssignment(0, List.of(2))), "done"));

        mockMvc.perform(put("/api/connections/1/topics/reassignments")
                        .param("topicName", "orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assignments":[{"partition":0,"replicaBrokerIds":[2]}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("provider refusal comes through as the same 501 contract")
    void providerRefusalIsNotImplemented() throws Exception {
        when(messaging.inspectTopic(any(), any())).thenThrow(new MqOperationException(
                "OPERATION_NOT_SUPPORTED", HttpStatus.NOT_IMPLEMENTED,
                "Topic administration is Kafka-only."));

        mockMvc.perform(get("/api/connections/1/topics/properties")
                        .param("topicName", "orders"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.code").value("OPERATION_NOT_SUPPORTED"));
    }
}
