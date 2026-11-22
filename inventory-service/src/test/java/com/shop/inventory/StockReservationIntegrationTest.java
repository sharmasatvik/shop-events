package com.shop.inventory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.events.EventHeaders;
import com.shop.events.EventTypes;
import com.shop.events.OrderPlaced;
import com.shop.events.Topics;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static com.shop.events.EventHeaders.EVENT_TYPE;
import static com.shop.events.EventTypes.ORDER_PLACED;
import static com.shop.events.EventTypes.STOCK_RESERVED;
import static com.shop.events.Topics.ORDER_EVENTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * inventory-service tested against real Postgres and Kafka. The test plays
 * order-service by publishing Order Placed events.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class StockReservationIntegrationTest {

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void duplicateOrderPlacedReservesStockOnlyOnce() throws Exception {
        final var placed = new OrderPlaced(UUID.randomUUID()
                , UUID.randomUUID()
                , "it-dup"
                , "BOOK-1"
                , 3
                , Instant.now());

        publish(placed);
        publish(placed);   // same eventId: a redelivery

        await().atMost(Duration.ofSeconds(10)).until(() -> available("BOOK-1") == 7);

        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(available("BOOK-1")).as("BOOK-1 available")
                    .isEqualTo(7);
            assertThat(countOutbox(placed.orderId(), STOCK_RESERVED))
                    .as("StockReserved rows").isEqualTo(1);
        });
    }

    @Test
    void notEnoughStockIsRejectedAndStockIsUntouched() throws Exception {
        final var placed = new OrderPlaced(UUID.randomUUID()
                , UUID.randomUUID()
                , "it-big"
                , "LAPTOP-1"
                , 5
                , Instant.now());

        publish(placed);

        await().atMost(Duration.ofSeconds(10)).until(() ->
                countOutbox(placed.orderId(), EventTypes.STOCK_REJECTED) == 1);

        assertThat(available("LAPTOP-1")).isEqualTo(2);
    }

    private void publish(final OrderPlaced event) throws Exception {
        final var record = new ProducerRecord<>(ORDER_EVENTS
                , event.orderId().toString()
                , mapper.writeValueAsString(event));

        record.headers().add(EVENT_TYPE, ORDER_PLACED.getBytes(StandardCharsets.UTF_8));

        kafka.send(record).get();
    }

    private int available(final String sku) {
        return jdbc.queryForObject("select available from stock where sku = ?"
                , Integer.class
                , sku);
    }

    private int countOutbox(final UUID orderId, final String eventType) {
        return jdbc.queryForObject("select count(*) from outbox where aggregate_id = ? and event_type = ?"
                , Integer.class
                , orderId
                , eventType);
    }
}