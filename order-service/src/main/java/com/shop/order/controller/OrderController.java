package com.shop.order.controller;

import com.shop.order.domain.Order;
import com.shop.order.dto.OrderResponse;
import com.shop.order.dto.PlaceOrderRequest;
import com.shop.order.ratelimit.RateLimiter;
import com.shop.order.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

import static org.springframework.http.HttpHeaders.RETRY_AFTER;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;

/**
 * Controller for API access to {@link Order}.
 */
@RestController
@RequestMapping("/orders")
public class OrderController {

    private final int maxOrders;

    private final RateLimiter rateLimiter;

    private final OrderService service;

    private final Duration window;

    public OrderController(final OrderService service
            , final RateLimiter rateLimiter
            , @Value("${rate-limit.place-order.max-requests:5}") final int maxOrders
            , @Value("${rate-limit.place-order.window-seconds:60}") final long windowSeconds) {
        this.maxOrders = maxOrders;
        this.rateLimiter = rateLimiter;
        this.service = service;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    /**
     * Placed an order in the system.
     *
     * @param orderRequest The order request.
     *
     * @return Response received for order placement.
     */
    @PostMapping
    public ResponseEntity<OrderResponse> place(@Valid @RequestBody final PlaceOrderRequest orderRequest) {
        final var decision = rateLimiter.tryAcquire("place-order:" + orderRequest.customerId()
                , maxOrders
                , window);

        // Throw error code: 429 too many requests if the request threshold is
        // exceeded.
        if (!decision.allowed()) {
            return ResponseEntity.status(TOO_MANY_REQUESTS)
                                 .header(RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()))
                                 .build();
        }

        final var order = service.placeOrder(orderRequest);

        return ResponseEntity.accepted()
                             .location(URI.create("/orders/" + order.id()))
                             .body(order);
    }

    /**
     * Fetches a specified order.
     *
     * @param id The unique identifier of the order to fetch.
     *
     * @return The order matching the specified identity.
     */
    @GetMapping("/{id}")
    public OrderResponse get(@PathVariable final UUID id) {
        return service.getOrder(id);
    }
}
