package com.shop.notification.config;

import com.shop.kafka.DeadLetterTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

import static com.shop.events.Topics.ORDER_EVENTS;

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
    NewTopic orderEventsDeadLetterTopic() {
        return TopicBuilder.name(DeadLetterTopics.of(ORDER_EVENTS, "notification-service"))
                           .partitions(3)
                           .replicas(1)
                           .build();
    }
}
