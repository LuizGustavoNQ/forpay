package com.forpay.payment;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatusCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
class PaymentStateWriter {
    private final JdbcClient db;
    private final ObjectMapper objectMapper;

    PaymentStateWriter(JdbcClient db, ObjectMapper objectMapper) {
        this.db = db;
        this.objectMapper = objectMapper;
    }

    @Transactional
    void complete(UUID paymentId, UUID ledgerTransactionId) {
        int updated = db.sql("""
                UPDATE payment_transaction
                SET status = 'COMPLETED', ledger_transaction_id = ?, updated_at = now()
                WHERE id = ? AND status = 'PROCESSING'""")
                .params(ledgerTransactionId, paymentId)
                .update();
        if (updated == 1) {
            appendEvent(paymentId, "PaymentCompleted", "COMPLETED", ledgerTransactionId, null);
        }
    }

    @Transactional
    void reject(UUID paymentId, HttpStatusCode status, String reason) {
        int updated = db.sql("""
                UPDATE payment_transaction
                SET status = 'REJECTED', failure_status = ?, failure_reason = ?, updated_at = now()
                WHERE id = ? AND status IN ('CREATED', 'PROCESSING')""")
                .params(status.value(), reason, paymentId)
                .update();
        if (updated == 1) {
            appendEvent(paymentId, "PaymentRejected", "REJECTED", null, status.value());
        }
    }

    private void appendEvent(
            UUID paymentId,
            String eventType,
            String status,
            UUID ledgerTransactionId,
            Integer failureStatus) {
        Map<String, Object> row = db.sql("""
                SELECT from_account_id, to_account_id, amount
                FROM payment_transaction WHERE id = ?""")
                .param(paymentId)
                .query()
                .singleRow();
        PaymentEvent event = new PaymentEvent(
                UUID.randomUUID(),
                1,
                eventType,
                paymentId,
                (UUID) row.get("from_account_id"),
                (UUID) row.get("to_account_id"),
                (java.math.BigDecimal) row.get("amount"),
                status,
                ledgerTransactionId,
                failureStatus,
                Instant.now());
        String payload;
        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Could not serialize payment event", exception);
        }
        db.sql("""
                INSERT INTO payment_event_outbox (id, aggregate_id, event_type, payload)
                VALUES (?, ?, ?, CAST(? AS jsonb))""")
                .params(event.eventId(), paymentId, eventType, payload)
                .update();
    }
}
