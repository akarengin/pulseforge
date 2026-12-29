package com.akarengin.pulseforge.ingestion.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.akarengin.pulseforge.common.exception.ResourceNotFoundException;
import com.akarengin.pulseforge.ingestion.dto.EventMessage;
import com.akarengin.pulseforge.ingestion.exception.PublishUnavailableException;
import com.akarengin.pulseforge.project.service.ProjectService;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EventPublisherTest {

    @Mock
    private IdempotencyService idempotency;

    @Mock
    private ProjectService projects;

    @Mock
    private EventPublishConfirmationService confirmations;

    @InjectMocks
    private EventPublisher publisher;

    private final EventMessage message = new EventMessage("click", Map.of(),
            UUID.randomUUID(), UUID.randomUUID(), "key-1");

    @Test
    void confirmedPublishMarksReservation() {
        when(idempotency.checkAndSet(message.workspaceId(), message.idempotencyKey())).thenReturn(true);
        publisher.publishEvent(message);
        verify(confirmations).publishAndConfirm(message);
        verify(idempotency).markConfirmed(message.workspaceId(), message.idempotencyKey());
    }

    @Test
    void confirmedDuplicateDoesNotPublish() {
        when(idempotency.isConfirmed(message.workspaceId(), message.idempotencyKey())).thenReturn(true);
        publisher.publishEvent(message);
        verifyNoInteractions(confirmations);
    }

    @Test
    void pendingDuplicateReturnsUnavailable() {
        assertThatThrownBy(() -> publisher.publishEvent(message)).isInstanceOf(PublishUnavailableException.class);
        verifyNoInteractions(confirmations);
    }

    @Test
    void redisFailureStillPublishes() {
        when(idempotency.checkAndSet(message.workspaceId(), message.idempotencyKey()))
                .thenThrow(new RuntimeException("Redis unavailable"));
        publisher.publishEvent(message);
        verify(confirmations).publishAndConfirm(message);
        verify(idempotency, never()).markConfirmed(any(), any());
    }

    @Test
    void missingProjectDoesNotPublish() {
        when(projects.getProject(message.workspaceId(), message.projectId()))
                .thenThrow(new ResourceNotFoundException("Project not found"));
        assertThatThrownBy(() -> publisher.publishEvent(message)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(confirmations, idempotency);
    }

    @Test
    void failedAndUnknownPublishesReleaseReservation() {
        for (PublishUnavailableException.Outcome outcome : PublishUnavailableException.Outcome.values()) {
            reset(idempotency, confirmations);
            when(idempotency.checkAndSet(message.workspaceId(), message.idempotencyKey())).thenReturn(true);
            doThrow(new PublishUnavailableException("Unavailable", outcome)).when(confirmations)
                    .publishAndConfirm(message);
            assertThatThrownBy(() -> publisher.publishEvent(message)).isInstanceOf(PublishUnavailableException.class);
            verify(idempotency).delete(message.workspaceId(), message.idempotencyKey());
            verify(idempotency, never()).markConfirmed(any(), any());
        }
    }
}
