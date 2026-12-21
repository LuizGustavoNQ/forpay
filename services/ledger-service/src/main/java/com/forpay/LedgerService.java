package com.forpay;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LedgerService {
    static final UUID CASH = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final JdbcClient db;

    LedgerService(JdbcClient db) {
        this.db = db;
    }

    @Transactional
    public void openAccount(UUID accountId) {
        if (accountId == null || CASH.equals(accountId)) {
            throw error(HttpStatus.BAD_REQUEST, "A customer account ID is required");
        }
        db.sql("INSERT INTO ledger_account (id) VALUES (?) ON CONFLICT (id) DO NOTHING")
                .param(accountId)
                .update();
    }

    /** Moves money atomically. The unique reference makes retries safe. */
    @Transactional
    public UUID post(String reference, String type, UUID from, UUID to, BigDecimal amount, UUID reverses) {
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2
                || amount.compareTo(new BigDecimal("1000000000")) > 0) {
            throw error(HttpStatus.BAD_REQUEST, "Invalid amount");
        }
        if (from == null || to == null || from.equals(to)) {
            throw error(HttpStatus.BAD_REQUEST, "Two different accounts are required");
        }
        String payload = type + "|" + from + "|" + to + "|" + amount.setScale(2);
        UUID id = UUID.randomUUID();
        int inserted = db.sql("""
                INSERT INTO journal (id, reference, payload, type, reverses_id)
                VALUES (?, ?, ?, ?, CAST(? AS uuid)) ON CONFLICT (reference) DO NOTHING""")
                .params(id, reference, payload, type, reverses == null ? null : reverses.toString())
                .update();
        if (inserted == 0) {
            var previous = db.sql("SELECT id, payload FROM journal WHERE reference = ?")
                    .param(reference).query().singleRow();
            if (!payload.equals(previous.get("payload"))) {
                throw error(HttpStatus.UNPROCESSABLE_CONTENT, "Idempotency key reused with another payload");
            }
            return (UUID) previous.get("id");
        }
        // Lock in a stable order to avoid deadlocks.
        var locked = db.sql("SELECT id, balance, system FROM ledger_account WHERE id IN (?, ?) ORDER BY id FOR UPDATE")
                .params(from, to).query().listOfRows();
        if (locked.size() != 2) {
            throw error(HttpStatus.NOT_FOUND, "Account not found");
        }
        for (var row : locked) {
            if (from.equals(row.get("id")) && !(Boolean) row.get("system")
                    && ((BigDecimal) row.get("balance")).compareTo(amount) < 0) {
                throw error(HttpStatus.UNPROCESSABLE_CONTENT, "Insufficient funds");
            }
        }
        move(id, from, amount.negate());
        move(id, to, amount);
        return id;
    }

    @Transactional
    public UUID reverse(UUID journalId) {
        var original = db.sql("SELECT type FROM journal WHERE id = ? FOR UPDATE")
                .param(journalId).query().listOfRows();
        if (original.isEmpty() || "REVERSAL".equals(original.getFirst().get("type"))) {
            throw error(HttpStatus.NOT_FOUND, "Reversible transaction not found");
        }
        var existingReversal = db.sql("SELECT id FROM journal WHERE reverses_id = ?")
                .param(journalId).query().listOfRows();
        if (!existingReversal.isEmpty()) {
            throw error(HttpStatus.CONFLICT, "Transaction has already been reversed");
        }
        var rows = db.sql("""
                SELECT e.ledger_account_id, e.amount FROM entry e JOIN journal j ON j.id = e.journal_id
                WHERE j.id = ? ORDER BY e.amount""")
                .param(journalId).query().listOfRows();
        if (rows.size() != 2) {
            throw error(HttpStatus.NOT_FOUND, "Reversible transaction not found");
        }
        // rows: [debit, credit]. The reversal moves money back from the credited account.
        return post("reversal:" + journalId, "REVERSAL", (UUID) rows.get(1).get("ledger_account_id"),
                (UUID) rows.get(0).get("ledger_account_id"), (BigDecimal) rows.get(1).get("amount"), journalId);
    }

    private void move(UUID journal, UUID account, BigDecimal amount) {
        db.sql("INSERT INTO entry (journal_id, ledger_account_id, amount) VALUES (?, ?, ?)")
                .params(journal, account, amount).update();
        db.sql("UPDATE ledger_account SET balance = balance + ? WHERE id = ?").params(amount, account).update();
    }

    List<Map<String, Object>> query(String sql, Object... params) {
        return db.sql(sql).params(params).query().listOfRows();
    }

    static ResponseStatusException error(HttpStatus status, String detail) {
        return new ResponseStatusException(status, detail);
    }
}
