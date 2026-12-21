package com.forpay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest
class LedgerServiceIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("forpay")
            .withUsername("forpay")
            .withPassword("forpay");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private JdbcClient db;

    @Autowired
    private LedgerService ledger;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void repeatedDepositPostsOnlyOnce() {
        UUID accountId = UUID.randomUUID();
        ledger.openAccount(accountId);
        String reference = "test:" + UUID.randomUUID();
        BigDecimal amount = new BigDecimal("25.00");

        UUID first = ledger.post(reference, "DEPOSIT", LedgerService.CASH, accountId, amount, null);
        UUID retry = ledger.post(reference, "DEPOSIT", LedgerService.CASH, accountId, amount, null);

        assertEquals(first, retry);
        assertEquals(2L, count("SELECT count(*) FROM entry WHERE journal_id = ?", first));
        BigDecimal balance = db.sql("SELECT balance FROM ledger_account WHERE id = ?")
                .param(accountId)
                .query(BigDecimal.class)
                .single();
        assertEquals(0, balance.compareTo(amount));
    }

    @Test
    void retryAfterCommittedTransferDoesNotPostTwice() {
        UUID source = UUID.randomUUID();
        UUID destination = UUID.randomUUID();
        ledger.openAccount(source);
        ledger.openAccount(destination);
        ledger.post("deposit:" + UUID.randomUUID(), "DEPOSIT", LedgerService.CASH, source,
                new BigDecimal("50.00"), null);

        String reference = "transfer:" + UUID.randomUUID();
        UUID committed = ledger.post(reference, "TRANSFER", source, destination, new BigDecimal("25.00"), null);
        UUID retry = ledger.post(reference, "TRANSFER", source, destination, new BigDecimal("25.00"), null);

        assertEquals(committed, retry);
        assertEquals(1L, count("SELECT count(*) FROM journal WHERE reference = ?", reference));
        assertEquals(2L, count("SELECT count(*) FROM entry WHERE journal_id = ?", committed));
        assertEquals(0, balance(source).compareTo(new BigDecimal("25.00")));
        assertEquals(0, balance(destination).compareTo(new BigDecimal("25.00")));
    }

    @Test
    void oneHundredConcurrentTransfersNeverOverdraw() throws Exception {
        UUID source = UUID.randomUUID();
        UUID destination = UUID.randomUUID();
        ledger.openAccount(source);
        ledger.openAccount(destination);
        ledger.post("deposit:" + UUID.randomUUID(), "DEPOSIT", LedgerService.CASH, source,
                new BigDecimal("100.00"), null);

        int transferCount = 100;
        ExecutorService executor = Executors.newFixedThreadPool(transferCount);
        CountDownLatch ready = new CountDownLatch(transferCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        String referencePrefix = "concurrent-transfer:" + UUID.randomUUID() + ":";
        try {
            for (int i = 0; i < transferCount; i++) {
                String reference = referencePrefix + i;
                results.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start concurrent transfers");
                    }
                    try {
                        ledger.post(reference, "TRANSFER", source, destination, new BigDecimal("10.00"), null);
                        return true;
                    } catch (ResponseStatusException exception) {
                        if (exception.getStatusCode().value() == HttpStatus.UNPROCESSABLE_CONTENT.value()) {
                            return false;
                        }
                        throw exception;
                    }
                }));
            }

            assertTrue(ready.await(30, TimeUnit.SECONDS), "Transfers did not become ready in time");
            start.countDown();
            int approved = 0;
            int rejected = 0;
            for (Future<Boolean> result : results) {
                if (result.get(120, TimeUnit.SECONDS)) {
                    approved++;
                } else {
                    rejected++;
                }
            }

            assertEquals(10, approved);
            assertEquals(90, rejected);
            assertEquals(0, balance(source).compareTo(BigDecimal.ZERO));
            assertEquals(0, balance(destination).compareTo(new BigDecimal("100.00")));
            assertEquals(10L, count("SELECT count(*) FROM journal WHERE reference LIKE ?",
                    referencePrefix + "%"));
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS), "Transfer workers did not stop");
        }
    }

    @Test
    void concurrentDuplicateReversalIsRejected() throws Exception {
        UUID source = UUID.randomUUID();
        UUID destination = UUID.randomUUID();
        ledger.openAccount(source);
        ledger.openAccount(destination);
        ledger.post("deposit:" + UUID.randomUUID(), "DEPOSIT", LedgerService.CASH, source,
                new BigDecimal("50.00"), null);
        UUID original = ledger.post("transfer:" + UUID.randomUUID(), "TRANSFER", source, destination,
                new BigDecimal("10.00"), null);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<UUID>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start concurrent reversals");
                    }
                    try {
                        return ledger.reverse(original);
                    } catch (ResponseStatusException exception) {
                        if (exception.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
                            return null;
                        }
                        throw exception;
                    }
                }));
            }

            assertTrue(ready.await(30, TimeUnit.SECONDS), "Reversals did not become ready in time");
            start.countDown();
            int reversed = 0;
            int rejected = 0;
            for (Future<UUID> result : results) {
                if (result.get(30, TimeUnit.SECONDS) == null) {
                    rejected++;
                } else {
                    reversed++;
                }
            }

            assertEquals(1, reversed);
            assertEquals(1, rejected);
            assertEquals(1L, count("SELECT count(*) FROM journal WHERE reverses_id = ?", original));
            ResponseStatusException secondReversal =
                    assertThrows(ResponseStatusException.class, () -> ledger.reverse(original));
            assertEquals(HttpStatus.CONFLICT, secondReversal.getStatusCode());
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS), "Reversal workers did not stop");
        }
    }

    @Test
    void databaseRejectsUnbalancedJournal() {
        UUID journalId = UUID.randomUUID();

        assertThrows(DataIntegrityViolationException.class, () -> transactions.executeWithoutResult(status -> {
            db.sql("""
                    INSERT INTO journal (id, reference, payload, type)
                    VALUES (?, ?, ?, 'DEPOSIT')""")
                    .params(journalId, "test:" + journalId, "invalid entry")
                    .update();
            db.sql("INSERT INTO entry (journal_id, ledger_account_id, amount) VALUES (?, ?, ?)")
                    .params(journalId, LedgerService.CASH, new BigDecimal("10.00"))
                    .update();
            db.sql("SET CONSTRAINTS entry_balanced IMMEDIATE").update();
        }));

        assertEquals(0L, count("SELECT count(*) FROM journal WHERE id = ?", journalId));
    }

    private long count(String sql, Object parameter) {
        return db.sql(sql).param(parameter).query(Long.class).single();
    }

    private BigDecimal balance(UUID accountId) {
        return db.sql("SELECT balance FROM ledger_account WHERE id = ?")
                .param(accountId)
                .query(BigDecimal.class)
                .single();
    }
}
