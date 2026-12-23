package com.forpay.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record PaymentEvent(
        UUID eventId,
        int eventVersion,
        String eventType,
        UUID paymentId,
        UUID fromAccountId,
        UUID toAccountId,
        BigDecimal amount,
        String status,
        UUID ledgerTransactionId,
        Integer failureStatus,
        Instant occurredAt) {}
