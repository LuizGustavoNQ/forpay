package com.forpay;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ApiController {
    record NewAccount(String name) {}
    record Deposit(UUID accountId, BigDecimal amount) {}
    record Transfer(UUID fromAccountId, UUID toAccountId, BigDecimal amount) {}

    private final LedgerService ledger;

    ApiController(LedgerService ledger) {
        this.ledger = ledger;
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> create(@RequestBody NewAccount body) {
        if (body.name() == null || body.name().isBlank() || body.name().length() > 80) {
            throw LedgerService.error(HttpStatus.BAD_REQUEST, "Name must have 1 to 80 characters");
        }
        UUID id = UUID.randomUUID();
        return ledger.query("INSERT INTO account (id, name) VALUES (?, ?) RETURNING id, name, balance",
                id, body.name().strip()).getFirst();
    }

    @GetMapping("/accounts")
    List<Map<String, Object>> accounts() {
        return ledger.query("SELECT id, name, balance FROM account WHERE NOT system ORDER BY name");
    }

    @GetMapping("/accounts/{id}/statement")
    List<Map<String, Object>> statement(@PathVariable UUID id) {
        return ledger.query("""
                SELECT j.id AS "transactionId", j.type, e.amount, j.posted_at AS "postedAt"
                FROM entry e JOIN journal j ON j.id = e.journal_id
                WHERE e.account_id = ? ORDER BY e.id DESC LIMIT 50""", id);
    }

    @PostMapping("/deposits")
    Map<String, UUID> deposit(@RequestHeader("Idempotency-Key") String key, @RequestBody Deposit body) {
        return Map.of("transactionId", ledger.post("client:" + key, "DEPOSIT",
                LedgerService.CASH, body.accountId(), body.amount(), null));
    }

    @PostMapping("/transfers")
    Map<String, UUID> transfer(@RequestHeader("Idempotency-Key") String key, @RequestBody Transfer body) {
        if (LedgerService.CASH.equals(body.fromAccountId()) || LedgerService.CASH.equals(body.toAccountId())) {
            throw LedgerService.error(HttpStatus.FORBIDDEN, "System account");
        }
        return Map.of("transactionId", ledger.post("client:" + key, "TRANSFER",
                body.fromAccountId(), body.toAccountId(), body.amount(), null));
    }

    @PostMapping("/transactions/{id}/reversals")
    Map<String, UUID> reverse(@PathVariable UUID id) {
        return Map.of("transactionId", ledger.reverse(id));
    }

    @GetMapping("/reconciliation")
    Map<String, Object> reconciliation() {
        return ledger.query("""
                SELECT (SELECT coalesce(sum(balance), 0) FROM account) AS "totalBalance",
                  (SELECT count(*) FROM account a WHERE a.balance <>
                    (SELECT coalesce(sum(amount), 0) FROM entry WHERE account_id = a.id)) AS "driftedAccounts"
                """).getFirst();
    }
}
