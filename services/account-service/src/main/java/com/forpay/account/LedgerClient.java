package com.forpay.account;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class LedgerClient {
    record LedgerAccount(UUID id, BigDecimal balance) {}
    record LegacyLedgerAccount(UUID id, String name) {}
    record OpenLedgerAccount(UUID accountId) {}

    private final RestClient client;

    LedgerClient(RestClient.Builder builder, @Value("${forpay.ledger.base-url}") String baseUrl) {
        client = builder.baseUrl(baseUrl).build();
    }

    void openAccount(UUID accountId) {
        client.post()
                .uri("/internal/v1/ledger-accounts")
                .body(new OpenLedgerAccount(accountId))
                .retrieve()
                .toBodilessEntity();
    }

    List<LegacyLedgerAccount> getLegacyAccounts() {
        List<LegacyLedgerAccount> accounts = client.get()
                .uri("/internal/v1/ledger-accounts/legacy")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (accounts == null) {
            throw new IllegalStateException("Ledger service returned an empty legacy account response");
        }
        return accounts;
    }

    BigDecimal getBalance(UUID accountId) {
        LedgerAccount account = client.get()
                .uri("/internal/v1/ledger-accounts/{id}", accountId)
                .retrieve()
                .body(LedgerAccount.class);
        if (account == null) {
            throw new IllegalStateException("Ledger service returned an empty account response");
        }
        return account.balance();
    }
}
