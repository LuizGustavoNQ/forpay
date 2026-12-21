package com.forpay.payment;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
class AccountClient {
    record Account(UUID id, String name, String status, BigDecimal balance) {}

    private final RestClient client;

    AccountClient(RestClient.Builder builder, @Value("${forpay.account.base-url}") String baseUrl) {
        client = builder.baseUrl(baseUrl).build();
    }

    List<Account> list(UUID ownerId) {
        try {
            List<Account> accounts = client.get()
                    .uri("/api/v1/accounts")
                    .header("X-ForPay-Owner", ownerId.toString())
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (accounts == null) {
                throw new IllegalStateException("Account service returned an empty account response");
            }
            return accounts;
        } catch (RestClientException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Account service unavailable; retry using the same Idempotency-Key",
                    exception);
        }
    }
}
