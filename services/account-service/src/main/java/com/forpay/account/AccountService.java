package com.forpay.account;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
class AccountService {
    private static final UUID LEGACY_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000022");

    record AccountView(UUID id, String name, String status, BigDecimal balance) {}
    record CreateResult(AccountView account, boolean created) {}
    record InternalAccount(UUID id, UUID ownerId, String status) {}

    private final JdbcClient db;
    private final LedgerClient ledger;

    AccountService(JdbcClient db, LedgerClient ledger) {
        this.db = db;
        this.ledger = ledger;
    }

    CreateResult create(UUID ownerId, String key, String name) {
        UUID proposedId = UUID.randomUUID();
        int inserted = db.sql("""
                INSERT INTO customer_account (id, owner_id, idempotency_key, name, status)
                VALUES (?, ?, ?, ?, 'PENDING')
                ON CONFLICT (owner_id, idempotency_key) DO NOTHING""")
                .params(proposedId, ownerId, key, name)
                .update();

        Map<String, Object> row = db.sql("""
                SELECT id, name, status FROM customer_account
                WHERE owner_id = ? AND idempotency_key = ?""")
                .params(ownerId, key)
                .query()
                .singleRow();
        if (!name.equals(row.get("name"))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Idempotency key reused with another account name");
        }

        UUID accountId = (UUID) row.get("id");
        if ("PENDING".equals(row.get("status"))) {
            try {
                ledger.openAccount(accountId);
            } catch (RestClientException exception) {
                throw ledgerUnavailable(exception);
            }
            db.sql("""
                    UPDATE customer_account SET status = 'ACTIVE'
                    WHERE id = ? AND status = 'PENDING'""")
                    .param(accountId)
                    .update();
        }

        AccountView account = account(accountId);
        return new CreateResult(account, inserted == 1);
    }

    List<AccountView> list(UUID ownerId) {
        List<Map<String, Object>> rows = db.sql("""
                SELECT id, name, status FROM customer_account
                WHERE owner_id = ? AND status = 'ACTIVE' ORDER BY created_at DESC""")
                .param(ownerId)
                .query()
                .listOfRows();
        try {
            return rows.stream()
                    .map(row -> new AccountView(
                            (UUID) row.get("id"),
                            (String) row.get("name"),
                            (String) row.get("status"),
                            ledger.getBalance((UUID) row.get("id"))))
                    .toList();
        } catch (RestClientException exception) {
            throw ledgerUnavailable(exception);
        }
    }

    InternalAccount getInternal(UUID accountId) {
        List<Map<String, Object>> rows = db.sql("""
                SELECT id, owner_id, status FROM customer_account WHERE id = ?""")
                .param(accountId)
                .query()
                .listOfRows();
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found");
        }
        Map<String, Object> row = rows.getFirst();
        return new InternalAccount(
                (UUID) row.get("id"), (UUID) row.get("owner_id"), (String) row.get("status"));
    }

    List<Map<String, Object>> statement(UUID ownerId, UUID accountId) {
        requireOwnedActive(ownerId, accountId);
        try {
            return ledger.getStatement(accountId);
        } catch (RestClientException exception) {
            throw ledgerUnavailable(exception);
        }
    }

    UUID deposit(UUID ownerId, UUID accountId, String key, BigDecimal amount) {
        requireOwnedActive(ownerId, accountId);
        if (key == null || key.isBlank() || key.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key");
        }
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2
                || amount.compareTo(new BigDecimal("1000000000")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid amount");
        }
        try {
            return ledger.deposit(ownerId, accountId, amount, key);
        } catch (RestClientException exception) {
            throw ledgerUnavailable(exception);
        }
    }

    private void requireOwnedActive(UUID ownerId, UUID accountId) {
        InternalAccount account = getInternal(accountId);
        if (!ownerId.equals(account.ownerId()) || !"ACTIVE".equals(account.status())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found");
        }
    }

    void importLegacyAccounts(List<LedgerClient.LegacyLedgerAccount> legacyAccounts) {
        for (LedgerClient.LegacyLedgerAccount legacyAccount : legacyAccounts) {
            db.sql("""
                    INSERT INTO customer_account (id, owner_id, idempotency_key, name, status)
                    VALUES (?, ?, ?, ?, 'ACTIVE')
                    ON CONFLICT (id) DO NOTHING""")
                    .params(legacyAccount.id(), LEGACY_OWNER_ID, "legacy:" + legacyAccount.id(),
                            legacyAccount.name())
                    .update();
        }
    }

    private AccountView account(UUID accountId) {
        Map<String, Object> row = db.sql("""
                SELECT id, name, status FROM customer_account WHERE id = ?""")
                .param(accountId)
                .query()
                .singleRow();
        try {
            return new AccountView(accountId, (String) row.get("name"), (String) row.get("status"),
                    ledger.getBalance(accountId));
        } catch (RestClientException exception) {
            throw ledgerUnavailable(exception);
        }
    }

    private ResponseStatusException ledgerUnavailable(RestClientException cause) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Ledger service unavailable; retry using the same Idempotency-Key", cause);
    }
}
