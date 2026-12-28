package com.akarengin.pulseforge.ingestion.exception;

import com.akarengin.pulseforge.ingestion.controller.EventIngestionController;
import com.akarengin.pulseforge.ingestion.service.PublishUnavailableException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = EventIngestionController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IngestionExceptionHandler {

    @ExceptionHandler(PublishUnavailableException.class)
    public ResponseEntity<Void> handlePublishUnavailable(PublishUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
}
