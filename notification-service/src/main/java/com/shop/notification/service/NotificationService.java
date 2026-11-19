package com.shop.notification.service;

import com.shop.notification.email.EmailSender;
import com.shop.notification.idempotency.RedisDeduplicator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Sends each notification at most once per event, releasing the claim on
 * failure so retries can resend.
 */
@Service
@Slf4j
public class NotificationService {

    private final EmailSender emailSender;

    private final RedisDeduplicator redisDeduplicator;

    public NotificationService(final EmailSender emailSender
            , final RedisDeduplicator redisDeduplicator) {
        this.emailSender = emailSender;
        this.redisDeduplicator = redisDeduplicator;
    }

    /**
     * Notifies a customer via email.
     *
     * @param eventId    The event identifier.
     * @param customerId The customer identifier.
     * @param subject    The subject of the email.
     * @param body       The body of the email.
     */
    public void notifyCustomer(final UUID eventId
            , final String customerId
            , final String subject
            , final String body) {

        if (!redisDeduplicator.claim(eventId)) {
            log.info("Duplicate event: [{}], notification already sent", eventId);
            return;
        }

        try {
            emailSender.send(customerId, subject, body);
        } catch (final Exception e) {
            redisDeduplicator.release(eventId);
            log.error("Error occurred while sending notification: ", e);
            throw e;
        }
    }
}
