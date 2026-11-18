package com.shop.order.config;

import com.shop.kafka.DeadLetterTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

import static com.shop.events.Topics.INVENTORY_EVENTS;
import static com.shop.events.Topics.ORDER_EVENTS;

/**
 * Topics are created on purpose, with a chosen partition count. In production
 * this usually lives in infrastructure code (Terraform, a platform team's config)
 * rather than in the app.
 */
@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(ORDER_EVENTS)
                           .partitions(3)
                           .replicas(1)
                           .build();
    }

    @Bean
    NewTopic inventoryEventsTopic() {
        return TopicBuilder.name(INVENTORY_EVENTS)
                           .partitions(3)
                           .replicas(1)
                           .build();
    }

    @Bean
    NewTopic inventoryEventsDeadLetterTopic() {
        return TopicBuilder.name(DeadLetterTopics.of(INVENTORY_EVENTS, "order-service"))
                           .partitions(3)
                           .replicas(1)
                           .build();
    }
}
