package com.forpay.payment;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "forpay.messaging.enabled", havingValue = "true", matchIfMissing = true)
class PaymentEventConsumer {
    private final PaymentEventInbox inbox;

    PaymentEventConsumer(PaymentEventInbox inbox) {
        this.inbox = inbox;
    }

    @KafkaListener(topics = "${forpay.messaging.payment-events-topic}")
    void consume(String payload) {
        inbox.accept(payload);
    }
}
