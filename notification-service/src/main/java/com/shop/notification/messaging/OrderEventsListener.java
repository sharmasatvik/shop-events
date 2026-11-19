package com.shop.notification.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.events.EventHeaders;
import com.shop.events.OrderConfirmed;
import com.shop.events.OrderPlaced;
import com.shop.events.OrderRejected;
import com.shop.notification.service.NotificationService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

import static com.shop.events.EventTypes.ORDER_CONFIRMED;
import static com.shop.events.EventTypes.ORDER_REJECTED;
import static com.shop.events.Topics.ORDER_EVENTS;

/**
 * Turns final order outcomes into customer notifications; {@link OrderPlaced} and
 * unknown types are ignored.
 */

@Component
public class OrderEventsListener {

    private final NotificationService notificationService;

    private final ObjectMapper objectMapper;

    public OrderEventsListener(final NotificationService notificationService
            , final ObjectMapper objectMapper) {
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = ORDER_EVENTS, concurrency = "3")
    public void onOrderEvent(final ConsumerRecord<String, String> record) throws JsonProcessingException {
        final var eventType = header(record);

        if (ORDER_CONFIRMED.equals(eventType)) {
            final var order = objectMapper.readValue(record.value(), OrderConfirmed.class);
            notificationService.notifyCustomer(order.eventId()
                    , order.customerId()
                    , "Order Confirmed"
                    , "Your order [" + order.orderId() + "] has been confirmed!"
                            + " Total Quantity: " + order.quantity() + " of SKU: " + order.sku());
        } else if (ORDER_REJECTED.equals(eventType)) {
            final var order = objectMapper.readValue(record.value(), OrderRejected.class);
            notificationService.notifyCustomer(order.eventId()
                    , order.customerId()
                    , "Order Rejected"
                    , "Your order [" + order.orderId() + "] has been rejected!"
                            + "Reason: " + order.reason());
        }
    }

    private static String header(final ConsumerRecord<?, ?> record) {
        final var h = record.headers().lastHeader(EventHeaders.EVENT_TYPE);
        return h == null
                ? null
                : new String(h.value(), StandardCharsets.UTF_8);
    }
}
