package com.forpay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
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
        db.sql("INSERT INTO ledger_account (id) VALUES (?)")
                .param(accountId)
                .update();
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
}
