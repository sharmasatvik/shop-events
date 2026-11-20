package com.shop.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.events.EventHeaders;
import com.shop.events.EventTypes;
import com.shop.events.StockRejected;
import com.shop.events.StockReserved;
import com.shop.order.domain.OrderStatus;
import com.shop.order.dto.OrderResponse;
import com.shop.order.dto.PlaceOrderRequest;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static com.shop.events.EventTypes.*;
import static com.shop.events.Topics.INVENTORY_EVENTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.ACCEPTED;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;

/**
 * order-service tested against real Postgres, Kafka and Redis. inventory-service
 * is not running: the test plays its part by publishing Stock Reserved /
 * Stock Rejected itself.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class OrderFlowIntegrationTest {

    @Autowired
    TestRestTemplate http;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StringRedisTemplate redis;

    @Test
    void placedOrderIsPublishedThroughTheOutbox() {
        final var orderId = placeOrder("it-outbox", "PEN-1", 1);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(countOutbox(orderId
                        , ORDER_PLACED
                        , true))
                        .isEqualTo(1));
    }

    @Test
    void stockReservedConfirmsTheOrderExactlyOnceAndCachesIt() throws Exception {
        final var orderId = placeOrder("it-confirm", "PEN-1", 2);
        final var reserved = new StockReserved(UUID.randomUUID()
                , orderId
                , "PEN-1"
                , 2
                , Instant.now());

        // Same event delivered twice, as Kafka may do after a crash.
        publish(INVENTORY_EVENTS, orderId, STOCK_RESERVED, reserved);
        publish(INVENTORY_EVENTS, orderId, STOCK_RESERVED, reserved);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(getOrder(orderId).status()).isEqualTo(OrderStatus.CONFIRMED));

        // "during": must STAY at 1 for 2 seconds, so the duplicate has had time to arrive and be skipped.
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).until(() ->
                countOutbox(orderId, EventTypes.ORDER_CONFIRMED, false) == 1);

        // GET above loaded a CONFIRMED order, so it's now cached.
        assertThat(redis.hasKey("order-service:orders:" + orderId)).isTrue();
    }

    @Test
    void stockRejectedRejectsTheOrderWithTheReason() throws Exception {
        final var orderId = placeOrder("it-reject", "LAPTOP-1", 5);
        final var rejected = new StockRejected(UUID.randomUUID()
                , orderId, "LAPTOP-1"
                , 5
                , "Only 2 available"
                , Instant.now());

        publish(INVENTORY_EVENTS, orderId, STOCK_REJECTED, rejected);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            final var order = getOrder(orderId);
            assertThat(order.status()).isEqualTo(OrderStatus.REJECTED);
            assertThat(order.rejectionReason()).isEqualTo("Only 2 available");
        });
    }

    @Test
    void sixthOrderWithinAMinuteIsRateLimited() {
        for (int i = 1; i <= 5; i++) {
            assertThat(post("it-spammer").getStatusCode()).isEqualTo(ACCEPTED);
        }

        final var blocked = post("it-spammer");
        assertThat(blocked.getStatusCode()).isEqualTo(TOO_MANY_REQUESTS);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotBlank();
    }

    private UUID placeOrder(final String customerId, final String sku, final int quantity) {
        final var response = http.postForEntity("/orders", new PlaceOrderRequest(customerId
                        , sku
                        , quantity)
                , OrderResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(ACCEPTED);

        return response.getBody().id();
    }

    private org.springframework.http.ResponseEntity<OrderResponse> post(final String customerId) {
        return http.postForEntity("/orders", new PlaceOrderRequest(customerId
                        , "PEN-1"
                        , 1)
                , OrderResponse.class);
    }

    private OrderResponse getOrder(final UUID orderId) {
        return http.getForObject("/orders/" + orderId, OrderResponse.class);
    }

    /**
     * Publishes an event exactly the way the other services' outbox relays do:
     * JSON value, orderId key, eventType header.
     */
    private void publish(final String topic, final UUID key, final String eventType, final Object event) throws Exception {
        final var record = new ProducerRecord<>(topic, key.toString(), mapper.writeValueAsString(event));
        record.headers().add(EventHeaders.EVENT_TYPE, eventType.getBytes(StandardCharsets.UTF_8));
        kafka.send(record).get();
    }

    private int countOutbox(final UUID orderId, final String eventType, final boolean publishedOnly) {
        final var sql = "select count(*) from outbox where aggregate_id = ? and event_type = ?"
                + (publishedOnly ? " and published_at is not null" : "");

        return jdbc.queryForObject(sql, Integer.class, orderId, eventType);
    }
}