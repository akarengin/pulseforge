package com.akarengin.pulseforge.ingestion.service;

import com.akarengin.pulseforge.ingestion.dto.EventMessage;
import com.akarengin.pulseforge.ingestion.exception.PublishUnavailableException;
import com.akarengin.pulseforge.project.service.ProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class EventPublisher {

    private final IdempotencyService idempotencyService;
    private final ProjectService projectService;
    private final EventPublishConfirmationService confirmationService;

    public void publishEvent(EventMessage eventMessage) {
        log.info("Publishing event to queue: workspaceId={}, type={}", eventMessage.workspaceId(),
                eventMessage.type());

        // Validates that the project exists and belongs to the workspace.
        projectService.getProject(eventMessage.workspaceId(), eventMessage.projectId());

        boolean keyReservedHere = false;
        boolean duplicateConfirmed = false;
        boolean duplicatePending = false;

        try {
            if (!idempotencyService.checkAndSet(eventMessage.workspaceId(),
                    eventMessage.idempotencyKey())) {
                duplicateConfirmed = idempotencyService.isConfirmed(eventMessage.workspaceId(),
                        eventMessage.idempotencyKey());
                duplicatePending = !duplicateConfirmed;
            } else {
                keyReservedHere = true;
            }
        } catch (RuntimeException e) {
            log.warn(
                    "Failed to check idempotency key, proceeding (fail-open): workspaceId={}, idempotencyKey={}, error={}",
                    eventMessage.workspaceId(), eventMessage.idempotencyKey(), e.getMessage(), e);
        }

        if (duplicateConfirmed) {
            return;
        }
        if (duplicatePending) {
            throw new PublishUnavailableException("Publish is still pending",
                    PublishUnavailableException.Outcome.UNKNOWN);
        }

        try {
            confirmationService.publishAndConfirm(eventMessage);
            if (keyReservedHere) {
                idempotencyService.markConfirmed(eventMessage.workspaceId(), eventMessage.idempotencyKey());
            }
            log.debug("Event published successfully: workspaceId={}, projectId={}",
                    eventMessage.workspaceId(), eventMessage.projectId());
        } catch (PublishUnavailableException e) {
            log.warn("Publish outcome {}: workspaceId={}, projectId={}",
                    e.outcome(), eventMessage.workspaceId(), eventMessage.projectId());
            if (keyReservedHere) {
                // UNKNOWN may already have reached the broker. Allow a retry and let
                // the database's unique key deduplicate any eventual deliveries.
                idempotencyService.delete(eventMessage.workspaceId(), eventMessage.idempotencyKey());
            }
            throw e;
        }
    }
}
