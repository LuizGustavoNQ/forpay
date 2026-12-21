package com.forpay.account;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;

@Component
class LedgerClient {
    record LedgerAccount(UUID id, BigDecimal balance) {}
    record LegacyLedgerAccount(UUID id, String name) {}
    record OpenLedgerAccount(UUID accountId) {}

    private final RestClient client;

    LedgerClient(
            RestClient.Builder builder,
            ClientHttpRequestInterceptor serviceBearerInterceptor,
            @Value("${forpay.ledger.base-url}") String baseUrl) {
        client = builder.baseUrl(baseUrl).requestInterceptor(serviceBearerInterceptor).build();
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

    List<Map<String, Object>> getStatement(UUID accountId) {
        List<Map<String, Object>> rows = client.get()
                .uri("/api/v1/accounts/{id}/statement", accountId)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (rows == null) {
            throw new IllegalStateException("Ledger service returned an empty statement response");
        }
        return rows;
    }

    UUID deposit(UUID ownerId, UUID accountId, BigDecimal amount, String key) {
        Map<String, UUID> result = client.post()
                .uri("/api/v1/deposits")
                .header("Idempotency-Key", "client:" + ownerId + ":" + key)
                .body(Map.of("accountId", accountId, "amount", amount))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (result == null || result.get("transactionId") == null) {
            throw new IllegalStateException("Ledger service returned an empty deposit response");
        }
        return result.get("transactionId");
    }
}
