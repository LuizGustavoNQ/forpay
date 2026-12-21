package com.forpay.payment;

import java.util.UUID;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
class AccountClient {
    record Account(UUID id, UUID ownerId, String status) {}

    private final RestClient client;

    AccountClient(
            RestClient.Builder builder,
            ClientHttpRequestInterceptor serviceBearerInterceptor,
            @Value("${forpay.account.base-url}") String baseUrl) {
        client = builder.baseUrl(baseUrl).requestInterceptor(serviceBearerInterceptor).build();
    }

    Optional<Account> find(UUID accountId) {
        try {
            Account account = client.get()
                    .uri("/internal/v1/accounts/{id}", accountId)
                    .retrieve()
                    .body(Account.class);
            if (account == null) {
                throw new IllegalStateException("Account service returned an empty account response");
            }
            return Optional.of(account);
        } catch (HttpClientErrorException.NotFound exception) {
            return Optional.empty();
        } catch (RestClientException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Account service unavailable; retry using the same Idempotency-Key",
                    exception);
        }
    }
}
