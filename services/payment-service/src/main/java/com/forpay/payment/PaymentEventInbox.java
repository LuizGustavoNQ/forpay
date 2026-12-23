package com.forpay.payment;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
class PaymentEventInbox {
    private final JdbcClient db;
    private final ObjectMapper objectMapper;

    PaymentEventInbox(JdbcClient db, ObjectMapper objectMapper) {
        this.db = db;
        this.objectMapper = objectMapper;
    }

    @Transactional
    void accept(String payload) {
        PaymentEvent event;
        try {
            event = objectMapper.readValue(payload, PaymentEvent.class);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("Invalid payment event payload", exception);
        }
        if (event.eventId() == null || event.eventType() == null || event.paymentId() == null) {
            throw new IllegalArgumentException("Payment event is missing required identifiers");
        }
        if (event.eventVersion() != 1) {
            throw new IllegalArgumentException("Unsupported payment event version");
        }
        db.sql("""
                INSERT INTO payment_event_inbox (event_id, event_type, payload)
                VALUES (?, ?, CAST(? AS jsonb))
                ON CONFLICT (event_id) DO NOTHING""")
                .params(event.eventId(), event.eventType(), payload)
                .update();
    }
}
