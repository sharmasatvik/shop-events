package com.shop.order.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.events.EventHeaders;
import com.shop.events.StockRejected;
import com.shop.events.StockReserved;
import com.shop.order.service.OrderService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

import static com.shop.events.EventTypes.STOCK_REJECTED;
import static com.shop.events.EventTypes.STOCK_RESERVED;
import static com.shop.events.Topics.INVENTORY_EVENTS;

/**
 * Routes inventory's results by the eventType header. Unknown types are ignored
 * on purpose: inventory can add a new event type later without breaking this
 * service (forward compatibility).
 */
@Component
public class InventoryEventsListener {

    private final OrderService orderService;

    private final ObjectMapper objectMapper;

    public InventoryEventsListener(final OrderService orderService
            , final ObjectMapper objectMapper) {
        this.orderService = orderService;
        this.objectMapper = objectMapper;
    }

    /**
     * Applies inventory's result to the order: StockReserved confirms it,
     * StockRejected rejects it, and other event types are ignored. Duplicate
     * deliveries are handled in OrderService.
     *
     * @param record key = orderId, value = event JSON.
     *
     * @throws JsonProcessingException if the JSON is malformed (not retried).
     */
    @KafkaListener(topics = INVENTORY_EVENTS, concurrency = "3")
    public void onInventoryEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        String eventType = header(record);

        if (STOCK_RESERVED.equals(eventType)) {
            orderService.handleStockReserved(objectMapper.readValue(record.value()
                    , StockReserved.class));
        } else if (STOCK_REJECTED.equals(eventType)) {
            orderService.handleStockRejected(objectMapper.readValue(record.value()
                    , StockRejected.class));
        }
    }

    private static String header(final ConsumerRecord<?, ?> record) {
        final var header = record.headers().lastHeader(EventHeaders.EVENT_TYPE);
        return header == null
                ? null
                : new String(header.value(), StandardCharsets.UTF_8);
    }
}