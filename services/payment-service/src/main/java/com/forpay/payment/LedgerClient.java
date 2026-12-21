package com.forpay.payment;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class LedgerClient {
    record Transfer(UUID fromAccountId, UUID toAccountId, BigDecimal amount) {}
    record LedgerTransaction(UUID transactionId) {}

    private final RestClient client;

    LedgerClient(
            RestClient.Builder builder,
            ClientHttpRequestInterceptor serviceBearerInterceptor,
            @Value("${forpay.ledger.base-url}") String baseUrl) {
        client = builder.baseUrl(baseUrl).requestInterceptor(serviceBearerInterceptor).build();
    }

    UUID postTransfer(UUID paymentId, Transfer transfer) {
        LedgerTransaction result = client.post()
                .uri("/api/v1/transfers")
                .header("Idempotency-Key", "payment:" + paymentId)
                .body(transfer)
                .retrieve()
                .body(LedgerTransaction.class);
        if (result == null || result.transactionId() == null) {
            throw new IllegalStateException("Ledger service returned an empty transaction response");
        }
        return result.transactionId();
    }
}
