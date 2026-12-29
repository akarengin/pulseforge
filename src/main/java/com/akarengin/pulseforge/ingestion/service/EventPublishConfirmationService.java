package com.akarengin.pulseforge.ingestion.service;

import com.akarengin.pulseforge.ingestion.dto.EventMessage;
import com.akarengin.pulseforge.ingestion.exception.PublishUnavailableException;
import com.akarengin.pulseforge.ingestion.config.RabbitConfig;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class EventPublishConfirmationService {

    private final RabbitTemplate rabbitTemplate;
    private final long timeoutMillis;

    public EventPublishConfirmationService(RabbitTemplate rabbitTemplate,
            @Value("${pulseforge.publisher.confirm-timeout-ms:3000}") long timeoutMillis) {
        this.rabbitTemplate = rabbitTemplate;
        this.timeoutMillis = timeoutMillis;
    }

    /**
     * Publish the event and wait a bounded time for the broker's confirmation.
     * Treat a negative confirmation or an unroutable return as a failure.
     * A timeout leaves the publish outcome unknown.
     */
    public void publishAndConfirm(EventMessage eventMessage) {
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EVENTS_EXCHANGE,
                    RabbitConfig.EVENTS_ROUTING_KEY, eventMessage, correlation);
            CorrelationData.Confirm confirm = correlation.getFuture().get(timeoutMillis, TimeUnit.MILLISECONDS);
            if (correlation.getReturned() != null) {
                throw new PublishUnavailableException("Event was returned as unroutable",
                        PublishUnavailableException.Outcome.FAILED);
            }
            if (!confirm.isAck()) {
                // Spring can synthesize a NACK with a reason when the connection closes.
                if (confirm.getReason() != null) {
                    throw new PublishUnavailableException("Broker confirmation was interrupted",
                            PublishUnavailableException.Outcome.UNKNOWN);
                }
                throw new PublishUnavailableException("Broker did not confirm event",
                        PublishUnavailableException.Outcome.FAILED);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PublishUnavailableException("Interrupted while waiting for confirmation",
                    PublishUnavailableException.Outcome.UNKNOWN, e);
        } catch (TimeoutException | ExecutionException | AmqpException e) {
            // A send or confirmation error can occur after the broker received the message.
            throw new PublishUnavailableException("Publish outcome is unknown",
                    PublishUnavailableException.Outcome.UNKNOWN, e);
        }
    }
}
