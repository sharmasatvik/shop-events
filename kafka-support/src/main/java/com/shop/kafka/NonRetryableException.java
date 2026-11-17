package com.shop.kafka;

/**
 * Thrown by a listener when retrying can't help (bad data, a permanent rejection
 * from a provider). The record goes straight to the dead letter topic, skipping
 * the retries.
 */
public class NonRetryableException extends RuntimeException {

    public NonRetryableException(final String message) {
        super(message);
    }
}
