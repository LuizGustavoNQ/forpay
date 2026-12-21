package com.forpay;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/ledger-accounts")
class InternalLedgerController {
    record OpenAccount(UUID accountId) {}

    private final LedgerService ledger;

    InternalLedgerController(LedgerService ledger) {
        this.ledger = ledger;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> open(@RequestBody OpenAccount body) {
        ledger.openAccount(body.accountId());
        return Map.of("accountId", body.accountId());
    }

    @GetMapping("/legacy")
    List<Map<String, Object>> legacyAccounts() {
        return ledger.query("""
                SELECT id, legacy_name AS name FROM ledger_account
                WHERE NOT system AND legacy_name IS NOT NULL AND legacy_name <> ''
                ORDER BY id""");
    }

    @GetMapping("/{id}")
    Map<String, Object> get(@PathVariable UUID id) {
        var row = ledger.query("SELECT id, balance FROM ledger_account WHERE id = ?", id);
        if (row.isEmpty()) {
            throw LedgerService.error(HttpStatus.NOT_FOUND, "Ledger account not found");
        }
        return row.getFirst();
    }
}
