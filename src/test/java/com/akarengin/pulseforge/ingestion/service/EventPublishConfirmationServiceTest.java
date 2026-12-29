package com.akarengin.pulseforge.ingestion.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.akarengin.pulseforge.ingestion.dto.EventMessage;
import com.akarengin.pulseforge.ingestion.exception.PublishUnavailableException;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class EventPublishConfirmationServiceTest {
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final EventPublishConfirmationService service = new EventPublishConfirmationService(rabbit, 20);
    private final EventMessage message = new EventMessage("click", Map.of(), UUID.randomUUID(), UUID.randomUUID(),
            "key");

    private void respond(boolean ack, boolean returned) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            if (returned) {
                correlation.setReturned(new ReturnedMessage(new Message(new byte[0], new MessageProperties()),
                        312, "NO_ROUTE", "exchange", "key"));
            }
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, null));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), eq(message), any(CorrelationData.class));
    }

    @Test
    void confirmedAndRoutedSucceeds() {
        respond(true, false);
        service.publishAndConfirm(message);
        verify(rabbit).convertAndSend(anyString(), anyString(), eq(message), any(CorrelationData.class));
    }

    @Test
    void nackIsDefiniteFailure() {
        respond(false, false);
        assertFailure(PublishUnavailableException.Outcome.FAILED);
    }

    @Test
    void returnedEvenWhenAckedIsDefiniteFailure() {
        respond(true, true);
        assertFailure(PublishUnavailableException.Outcome.FAILED);
    }

    @Test
    void timeoutIsUnknown() {
        assertFailure(PublishUnavailableException.Outcome.UNKNOWN);
    }

    @Test
    void connectionNackIsUnknown() {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "Connection closed"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), eq(message), any(CorrelationData.class));
        assertFailure(PublishUnavailableException.Outcome.UNKNOWN);
    }

    @Test
    void sendExceptionIsConservativelyUnknown() {
        doThrow(new org.springframework.amqp.AmqpIOException(new java.io.IOException("connection lost")))
                .when(rabbit).convertAndSend(anyString(), anyString(), eq(message), any(CorrelationData.class));
        assertFailure(PublishUnavailableException.Outcome.UNKNOWN);
    }

    private void assertFailure(PublishUnavailableException.Outcome outcome) {
        assertThatThrownBy(() -> service.publishAndConfirm(message))
                .isInstanceOfSatisfying(PublishUnavailableException.class,
                        exception -> org.assertj.core.api.Assertions.assertThat(exception.outcome())
                                .isEqualTo(outcome));
    }
}
