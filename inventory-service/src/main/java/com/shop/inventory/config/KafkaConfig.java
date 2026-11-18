package com.shop.inventory.config;

import com.shop.events.Topics;
import com.shop.kafka.DeadLetterTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Configuration file for Kafka.
 */
@Configuration
public class KafkaConfig {

    /**
     * Deliberately declared here so that the service starts correctly even if
     * order-service hasn't been run yet.
     */
    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(Topics.ORDER_EVENTS)
                           .partitions(3)
                           .replicas(1)
                           .build();
    }

    /**
     * Deliberately declared here so that the service starts correctly even if
     * inventory-service hasn't been run yet.
     */
    @Bean
    NewTopic inventoryEventsTopic() {
        return TopicBuilder.name(Topics.INVENTORY_EVENTS)
                           .partitions(3)
                           .replicas(1)
                           .build();
    }

    @Bean
    NewTopic orderEventsDeadLetterTopic() {
        return TopicBuilder.name(DeadLetterTopics.of(Topics.ORDER_EVENTS, "inventory-service"))
                           .partitions(3)
                           .replicas(1)
                           .build();
    }
}