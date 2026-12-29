package com.akarengin.pulseforge.ingestion.exception;

public class PublishUnavailableException extends RuntimeException {

    public enum Outcome {
        FAILED,
        UNKNOWN
    }

    private final Outcome outcome;

    public PublishUnavailableException(String message, Outcome outcome) {
        super(message);
        this.outcome = outcome;
    }

    public PublishUnavailableException(String message, Outcome outcome, Throwable cause) {
        super(message, cause);
        this.outcome = outcome;
    }

    public Outcome outcome() {
        return outcome;
    }
}
