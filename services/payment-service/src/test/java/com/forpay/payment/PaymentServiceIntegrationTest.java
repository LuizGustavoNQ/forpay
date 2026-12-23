package com.forpay.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest
class PaymentServiceIntegrationTest {
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID SOURCE = UUID.randomUUID();
    private static final UUID DESTINATION = UUID.randomUUID();

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("forpay_payment")
            .withUsername("forpay_payment")
            .withPassword("forpay_payment");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("forpay.messaging.enabled", () -> false);
    }

    @Autowired
    private PaymentService payments;

    @Autowired
    private JdbcClient db;

    @Autowired
    private PaymentEventInbox inbox;

    @MockitoBean
    private AccountClient accounts;

    @MockitoBean
    private LedgerClient ledger;

    @BeforeEach
    void configureOwnedAccounts() {
        when(accounts.find(SOURCE)).thenReturn(Optional.of(new AccountClient.Account(SOURCE, OWNER, "ACTIVE")));
        when(accounts.find(DESTINATION))
                .thenReturn(Optional.of(new AccountClient.Account(DESTINATION, OWNER, "ACTIVE")));
    }

    @Test
    void retryAfterLedgerCommitAndLostResponseCompletesOnePayment() {
        AtomicBoolean loseFirstResponse = new AtomicBoolean(true);
        Map<UUID, UUID> committedLedgerTransactions = new ConcurrentHashMap<>();
        when(ledger.postTransfer(any(UUID.class), any(LedgerClient.Transfer.class)))
                .thenAnswer(invocation -> {
                    UUID paymentId = invocation.getArgument(0);
                    UUID ledgerTransactionId = committedLedgerTransactions.computeIfAbsent(
                            paymentId, ignored -> UUID.randomUUID());
                    if (loseFirstResponse.getAndSet(false)) {
                        throw new ResourceAccessException("Simulated response loss after ledger commit");
                    }
                    return ledgerTransactionId;
                });

        PaymentService.Outcome firstAttempt =
                payments.transfer(OWNER, "timeout-retry", SOURCE, DESTINATION, new BigDecimal("25.00"));
        PaymentService.Outcome retry =
                payments.transfer(OWNER, "timeout-retry", SOURCE, DESTINATION, new BigDecimal("25.00"));

        assertEquals(HttpStatus.ACCEPTED, firstAttempt.httpStatus());
        assertEquals("PROCESSING", firstAttempt.payment().status());
        assertEquals(HttpStatus.OK, retry.httpStatus());
        assertEquals("COMPLETED", retry.payment().status());
        assertEquals(firstAttempt.payment().id(), retry.payment().id());
        assertEquals(committedLedgerTransactions.get(retry.payment().id()), retry.payment().ledgerTransactionId());
        assertEquals(1L, countByKey("timeout-retry"));
        assertEquals(1L, countOutboxEvents(retry.payment().id()));
        verify(ledger, times(2)).postTransfer(any(UUID.class), any(LedgerClient.Transfer.class));
    }

    @Test
    void reusingKeyWithAnotherPayloadIsRejected() {
        when(ledger.postTransfer(any(UUID.class), any(LedgerClient.Transfer.class)))
                .thenReturn(UUID.randomUUID());
        payments.transfer(OWNER, "same-key", SOURCE, DESTINATION, new BigDecimal("10.00"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> payments.transfer(OWNER, "same-key", SOURCE, DESTINATION, new BigDecimal("20.00")));

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatusCode());
        assertEquals(1L, countByKey("same-key"));
    }

    @Test
    void transferToAnotherOwnersAccountIsRejectedBeforePosting() {
        when(accounts.find(DESTINATION)).thenReturn(Optional.of(
                new AccountClient.Account(DESTINATION, UUID.randomUUID(), "ACTIVE")));

        PaymentService.Outcome result =
                payments.transfer(OWNER, "foreign-destination", SOURCE, DESTINATION, new BigDecimal("10.00"));

        assertEquals(HttpStatus.NOT_FOUND, result.httpStatus());
        assertEquals("REJECTED", result.payment().status());
        assertEquals(1L, countOutboxEvents(result.payment().id()));
        verify(ledger, never()).postTransfer(any(UUID.class), any(LedgerClient.Transfer.class));
    }

    @Test
    void redeliveredEventIsRecordedOnlyOnce() {
        UUID eventId = UUID.randomUUID();
        String payload = """
                {
                  "eventId": "%s",
                  "eventVersion": 1,
                  "eventType": "PaymentCompleted",
                  "paymentId": "%s",
                  "fromAccountId": "%s",
                  "toAccountId": "%s",
                  "amount": 10.00,
                  "status": "COMPLETED",
                  "ledgerTransactionId": "%s",
                  "failureStatus": null,
                  "occurredAt": "2026-12-22T12:00:00Z"
                }
                """.formatted(eventId, UUID.randomUUID(), SOURCE, DESTINATION, UUID.randomUUID());

        inbox.accept(payload);
        inbox.accept(payload);

        assertEquals(1L, db.sql("SELECT count(*) FROM payment_event_inbox WHERE event_id = ?")
                .param(eventId)
                .query(Long.class)
                .single());
    }

    private long countByKey(String key) {
        return db.sql("SELECT count(*) FROM payment_transaction WHERE owner_id = ? AND idempotency_key = ?")
                .params(OWNER, key)
                .query(Long.class)
                .single();
    }

    private long countOutboxEvents(UUID paymentId) {
        return db.sql("SELECT count(*) FROM payment_event_outbox WHERE aggregate_id = ?")
                .param(paymentId)
                .query(Long.class)
                .single();
    }
}
