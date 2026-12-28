package com.akarengin.pulseforge.processing;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.akarengin.pulseforge.ingestion.dto.EventMessage;
import com.akarengin.pulseforge.ingestion.service.EventPersistenceService;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class EventConsumerTest {

    @Mock
    private EventPersistenceService eventPersistenceService;

    @Mock
    private Channel channel;

    @Mock
    private Message message;

    @Mock
    private MessageProperties messageProperties;

    @InjectMocks
    private EventConsumer eventConsumer;

    @Test
    void consumeEvent_onSuccess_acknowledgesMessage() throws IOException {
        // Arrange
        UUID workspaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        long deliveryTag = 1L;

        EventMessage eventMessage = new EventMessage(
                "user_login",
                Map.of("userId", 123),
                workspaceId,
                projectId,
                "dedup-key-1");

        when(message.getMessageProperties()).thenReturn(messageProperties);
        when(messageProperties.getDeliveryTag()).thenReturn(deliveryTag);

        // Act
        eventConsumer.consumeEvent(eventMessage, message, channel);

        // Assert: verify ACK was called (message processed successfully)
        verify(eventPersistenceService).persist(eq(workspaceId), eq(projectId), any());
        verify(channel).basicAck(deliveryTag, false);
    }

    @Test
    void consumeEvent_onException_rejectsMessageToDLQ() throws IOException {
        // Arrange
        UUID workspaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        long deliveryTag = 2L;

        EventMessage eventMessage = new EventMessage(
                "deploy",
                Map.of("service", "api"),
                workspaceId,
                projectId,
                "dedup-key-2");

        when(message.getMessageProperties()).thenReturn(messageProperties);
        when(messageProperties.getDeliveryTag()).thenReturn(deliveryTag);

        // Mock exception during processing
        when(eventPersistenceService.persist(eq(workspaceId), eq(projectId), any()))
                .thenThrow(new RuntimeException("Database connection failed"));

        // Act
        eventConsumer.consumeEvent(eventMessage, message, channel);

        // Assert: verify NACK was called (requeue=false sends to DLQ)
        verify(channel).basicNack(deliveryTag, false, false);
    }

    @Test
    void consumeEvent_onIOException_rejectsMessageToDLQ() throws IOException {
        // Arrange
        UUID workspaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        long deliveryTag = 3L;

        EventMessage eventMessage = new EventMessage(
                "error_event",
                Map.of("level", "critical"),
                workspaceId,
                projectId,
                "dedup-key-3");

        when(message.getMessageProperties()).thenReturn(messageProperties);
        when(messageProperties.getDeliveryTag()).thenReturn(deliveryTag);

        // Mock IO exception during ACK
        when(eventPersistenceService.persist(eq(workspaceId), eq(projectId), any()))
                .thenThrow(new RuntimeException("Channel closed unexpectedly"));

        // Act
        eventConsumer.consumeEvent(eventMessage, message, channel);

        // Assert: verify NACK was called to route to DLQ
        verify(channel).basicNack(deliveryTag, false, false);
    }

    @Test
    void consumeEvent_onIdempotencyDuplicate_acknowledgesMessage() throws IOException {
        assertIntegrityFailureDisposition(integrityViolation("23505", "uk_workspace_idempotency"), true);
    }

    @Test
    void consumeEvent_onDifferentUniqueConstraint_rejectsMessage() throws IOException {
        assertIntegrityFailureDisposition(integrityViolation("23505", "other_unique_constraint"), false);
    }

    @Test
    void consumeEvent_onForeignKeyViolation_rejectsMessage() throws IOException {
        assertIntegrityFailureDisposition(integrityViolation("23503", "events_workspace_id_fkey"), false);
    }

    @Test
    void consumeEvent_onMissingConstraintInformation_rejectsMessage() throws IOException {
        assertIntegrityFailureDisposition(integrityViolation("23505", null), false);
    }

    @Test
    void consumeEvent_onUnwrappedIntegrityViolation_rejectsMessage() throws IOException {
        assertIntegrityFailureDisposition(new DataIntegrityViolationException("Unknown violation"), false);
    }

    @Test
    void consumeEvent_onMissingSqlStateWithMatchingConstraint_acknowledgesMessage() throws IOException {
        assertIntegrityFailureDisposition(integrityViolation(null, "uk_workspace_idempotency"), true);
    }

    private static DataIntegrityViolationException integrityViolation(String sqlState, String constraintName) {
        var violation = new ConstraintViolationException(
                "Constraint violation", new SQLException("Database error", sqlState), constraintName);
        return new DataIntegrityViolationException("Persistence failed", new RuntimeException(violation));
    }

    private void assertIntegrityFailureDisposition(DataIntegrityViolationException failure, boolean acknowledge)
            throws IOException {
        UUID workspaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        long deliveryTag = 4L;
        EventMessage eventMessage = new EventMessage(
                "test", Map.of("value", 1), workspaceId, projectId, "dedup-key-4");

        when(message.getMessageProperties()).thenReturn(messageProperties);
        when(messageProperties.getDeliveryTag()).thenReturn(deliveryTag);
        when(eventPersistenceService.persist(eq(workspaceId), eq(projectId), any())).thenThrow(failure);

        eventConsumer.consumeEvent(eventMessage, message, channel);

        if (acknowledge) {
            verify(channel).basicAck(deliveryTag, false);
            verify(channel, never()).basicNack(deliveryTag, false, false);
        } else {
            verify(channel).basicNack(deliveryTag, false, false);
            verify(channel, never()).basicAck(deliveryTag, false);
        }
    }
}
