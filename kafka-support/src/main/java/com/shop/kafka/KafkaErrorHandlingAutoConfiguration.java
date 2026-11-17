package com.shop.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

/**
 * One error-handling policy for every {@code @KafkaListener} in every service:
 * retry with exponential backoff (1s, 2s, 4s), then publish the record to
 * {@code <topic>.<spring.application.name>.DLT} and move on. Nothing is lost.
 * <p>
 * A service can replace it by declaring its own CommonErrorHandler bean.
 */
@AutoConfiguration
public class KafkaErrorHandlingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(CommonErrorHandler.class)
    DefaultErrorHandler kafkaErrorHandler(final KafkaOperations<?, ?> kafkaTemplate
            , @Value("${spring.application.name}") final String applicationName
            , @Value("${kafka.retry.max-retries:3}") final int maxRetries
            , @Value("${kafka.retry.initial-interval-ms:1000}") final long initialInterval
            , @Value("${kafka.retry.multiplier:2.0}") final double multiplier) {

        // Same partition number as the original, so per-key ordering survives into the DLT.
        final var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate, (record, exception)
                -> new TopicPartition(DeadLetterTopics.of(record.topic()
                , applicationName)
                , record.partition()));

        final var backoff = new ExponentialBackOffWithMaxRetries(maxRetries);
        backoff.setInitialInterval(initialInterval);
        backoff.setMultiplier(multiplier);

        final var handler = new DefaultErrorHandler(recoverer, backoff);
        handler.addNotRetryableExceptions(JsonProcessingException.class
                , NonRetryableException.class);

        return handler;
    }
}
