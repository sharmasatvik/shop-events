package com.shop.kafka;

/**
 * Naming rule for dead letter topics: one per topic per consuming service.
 */
public class DeadLetterTopics {

    public DeadLetterTopics() {
    }

    /**
     * e.g. of("order-events", "inventory-service") = "order-events.inventory-service.DLT"
     */
    public static String of(final String topic, final String applicationName) {
        return topic + "." + applicationName + ".DLT";
    }
}
