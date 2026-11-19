package com.shop.notification.idempotency;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * Remembers handled events in Redis instead of a database table.
 * <p>
 * Claim-then-release: the key is claimed BEFORE sending, so a duplicate delivery
 * running at the same time is skipped. If sending fails, the claim is released
 * so the retry (or a later DLT replay) can send it.
 * <p>
 * Worst case, a crash right after sending: the email goes out twice. For
 * notifications that's acceptable; for money it isn't, which is why inventory
 * and order keep this in their database.
 */
@Component
public class RedisDeduplicator {

    private static final Duration KEEP_FOR = Duration.ofDays(7);

    private final StringRedisTemplate redisTemplate;

    public RedisDeduplicator(final StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * Return true if this caller is the first to handle the event.
     *
     * @param eventId The event being handled.
     *
     * @return {@code true}, only when this event is being handled for the first
     * time.
     */
    public boolean claim(final UUID eventId) {
        return Boolean.TRUE.equals(redisTemplate.opsForValue()
                                                .setIfAbsent(key(eventId)
                                                        , "1"
                                                        , KEEP_FOR));
    }

    /**
     * Release the event if it fails.
     *
     * @param eventId The event to release.
     */
    public void release(final UUID eventId) {
        redisTemplate.delete(key(eventId));
    }

    /**
     * The key template for an event.
     *
     * @param eventId The event identifier.
     *
     * @return The created key using the template.
     */
    private static String key(final UUID eventId) {
        return "notification-service:processed:" + eventId;
    }
}
