package com.shop.notification.email;


import com.shop.kafka.NonRetryableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stand-in for an email provider (SES, SendGrid). Behaviour depends on the
 * customerId, so we can trigger each failure type on purpose:
 * <ul>
 *     <li>{@code flaky-*}: fails twice, then succeeds (retries fix it)</li>
 *     <li>{@code down-*}: always fails with a temporary error (retries exhausted, goes to DLT)</li>
 *     <li>{@code bounce-*}: mailbox doesn't exist (permanent, goes straight to DLT, no retries)</li>
 * </ul>
 */
@Component
@Slf4j
public class EmailSender {

    private final Map<String, Integer> attempts = new ConcurrentHashMap<>();

    public void send(final String customerId, final String subject, String body) {
        if (customerId.startsWith("bounce")) {
            throw new NonRetryableException("Mailbox for [" + customerId + "] does not exist");
        }

        if (customerId.startsWith("down")) {
            throw new NonRetryableException("Email provider unavailable for [" + customerId + "]");
        }

        if (customerId.startsWith("flaky") && attempts.merge(customerId, 1, Integer::sum) <= 2) {
            throw new IllegalStateException("Email provider timeout, attempt " + attempts.get(customerId));
        }

        attempts.remove(customerId);

        log.info("EMAIL to [{}]: [{}] [{}]", customerId, subject, body);
    }
}
