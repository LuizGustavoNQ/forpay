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
