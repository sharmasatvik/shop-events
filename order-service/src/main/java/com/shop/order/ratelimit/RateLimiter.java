package com.shop.order.ratelimit;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Fixed-window rate limiter shared by all instances of this service.
 * The Lua script runs atomically inside Redis, so INCR and EXPIRE can never be
 * split by a crash.
 */
@Component
@Slf4j
public class RateLimiter {

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> INCREMENT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            return {count, redis.call('TTL', KEYS[1])}
            """, List.class);

    private final StringRedisTemplate redis;

    public RateLimiter(final StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Counts one request against {@code key}.
     * <p>
     * If Redis is unreachable the request is allowed and a warning
     * is logged.
     */
    @SuppressWarnings("unchecked")
    public Decision tryAcquire(final String key
            , final int maxRequests
            , final Duration window) {
        try {
            List<Long> result = redis.execute(INCREMENT
                    , List.of("order-service:ratelimit:" + key), String.valueOf(window.toSeconds()));

            final var count = result.get(0);
            final var secondsLeft = Math.max(result.get(1), 0);

            return new Decision(count <= maxRequests, secondsLeft);
        } catch (Exception e) {
            log.warn("Rate limiter unavailable, allowing request: {}", e.getMessage());

            return new Decision(true, 0);
        }
    }

    public record Decision(boolean allowed, long retryAfterSeconds) {
    }
}
