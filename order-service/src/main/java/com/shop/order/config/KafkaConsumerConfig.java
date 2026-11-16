package com.shop.order.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Error handling for every {@code @KafkaListener} in this service: retries 3
 * times, 1s apart, then logs and skips. Bad JSON is never retried.
 */
@Configuration
public class KafkaConsumerConfig {

    /**
     * Retry, then log and skip.
     */
    @Bean
    DefaultErrorHandler errorHandler() {
        final var handler = new DefaultErrorHandler(new FixedBackOff(1000L, 3));

        handler.addNotRetryableExceptions(JsonProcessingException.class);

        return handler;
    }
}
