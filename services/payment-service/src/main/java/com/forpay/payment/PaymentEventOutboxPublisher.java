package com.forpay.payment;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.common.KafkaException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
@ConditionalOnProperty(name = "forpay.messaging.enabled", havingValue = "true", matchIfMissing = true)
class PaymentEventOutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(PaymentEventOutboxPublisher.class);

    private final JdbcClient db;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final int batchSize;
    private final long publishTimeoutMs;

    PaymentEventOutboxPublisher(
            JdbcClient db,
            KafkaTemplate<String, String> kafka,
            @Value("${forpay.messaging.payment-events-topic}") String topic,
            @Value("${forpay.messaging.outbox-batch-size}") int batchSize,
            @Value("${forpay.messaging.publish-timeout}") long publishTimeoutMs) {
        this.db = db;
        this.kafka = kafka;
        this.topic = topic;
        this.batchSize = batchSize;
        this.publishTimeoutMs = publishTimeoutMs;
    }

    @Scheduled(fixedDelayString = "${forpay.messaging.outbox-poll-interval}")
    @Transactional
    void publishPendingEvents() {
        List<Map<String, Object>> events = db.sql("""
                SELECT id, payload::text AS payload
                FROM payment_event_outbox
                WHERE published_at IS NULL AND next_attempt_at <= now()
                ORDER BY created_at, id
                LIMIT ?
                FOR UPDATE SKIP LOCKED""")
                .param(batchSize)
                .query()
                .listOfRows();
        for (Map<String, Object> event : events) {
            UUID eventId = (UUID) event.get("id");
            try {
                kafka.send(topic, eventId.toString(), (String) event.get("payload"))
                        .get(publishTimeoutMs, TimeUnit.MILLISECONDS);
                db.sql("""
                        UPDATE payment_event_outbox
                        SET published_at = now(), last_error = NULL
                        WHERE id = ? AND published_at IS NULL""")
                        .param(eventId)
                        .update();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                log.warn("Interrupted while publishing payment event {}", eventId, exception);
                recordFailure(eventId, exception);
                return;
            } catch (ExecutionException | TimeoutException | KafkaException exception) {
                log.warn("Could not publish payment event {}; it will be retried", eventId, exception);
                recordFailure(eventId, exception);
            }
        }
    }

    private void recordFailure(UUID eventId, Exception exception) {
        db.sql("""
                UPDATE payment_event_outbox
                SET attempts = attempts + 1,
                    next_attempt_at = now() + make_interval(secs => LEAST(300, power(2, LEAST(attempts + 1, 8))::integer)),
                    last_error = ?
                WHERE id = ? AND published_at IS NULL""")
                .params(exception.getClass().getSimpleName(), eventId)
                .update();
    }
}
