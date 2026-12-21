package com.forpay.gateway;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import jakarta.servlet.http.HttpServletRequest;

@Component
class GatewayForwarder {
    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "connection",
            "content-length",
            "host",
            "keep-alive",
            "proxy-authenticate",
            "proxy-authorization",
            "te",
            "trailer",
            "transfer-encoding",
            "upgrade",
            "x-forpay-owner");

    private final RestClient client;
    private final String accountUrl;
    private final String paymentUrl;
    private final String ledgerUrl;

    GatewayForwarder(
            RestClient.Builder builder,
            @Value("${forpay.gateway.account-url}") String accountUrl,
            @Value("${forpay.gateway.payment-url}") String paymentUrl,
            @Value("${forpay.gateway.ledger-url}") String ledgerUrl) {
        this.client = builder.build();
        this.accountUrl = accountUrl;
        this.paymentUrl = paymentUrl;
        this.ledgerUrl = ledgerUrl;
    }

    ResponseEntity<byte[]> forward(HttpServletRequest request, byte[] body) {
        String path = request.getRequestURI();
        String serviceUrl = serviceUrl(path);
        String query = request.getQueryString();
        URI target = URI.create(serviceUrl + path + (query == null ? "" : "?" + query));
        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        RestClient.RequestBodySpec outgoing = client.method(method)
                .uri(target)
                .headers(headers -> copyRequestHeaders(request, headers));
        if (body.length > 0) {
            outgoing.body(body);
        }
        return outgoing.exchange((clientRequest, clientResponse) -> {
            HttpHeaders responseHeaders = new HttpHeaders();
            clientResponse.getHeaders().forEach((name, values) -> {
                if (!HOP_BY_HOP_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                    responseHeaders.put(name, values);
                }
            });
            return ResponseEntity.status(clientResponse.getStatusCode())
                    .headers(responseHeaders)
                    .body(clientResponse.getBody().readAllBytes());
        });
    }

    ResponseEntity<byte[]> ui() {
        return client.get()
                .uri(URI.create(ledgerUrl + "/"))
                .exchange((request, response) -> ResponseEntity.status(response.getStatusCode())
                        .headers(response.getHeaders())
                        .body(response.getBody().readAllBytes()));
    }

    ResponseEntity<byte[]> staticAsset(HttpServletRequest request) {
        return client.get()
                .uri(URI.create(ledgerUrl + request.getRequestURI()))
                .exchange((clientRequest, clientResponse) -> ResponseEntity
                        .status(clientResponse.getStatusCode())
                        .headers(clientResponse.getHeaders())
                        .body(clientResponse.getBody().readAllBytes()));
    }

    private String serviceUrl(String path) {
        if ("/api/v1/accounts".equals(path)
                || path.startsWith("/api/v1/accounts/")
                || "/api/v1/deposits".equals(path)) {
            return accountUrl;
        }
        if (path.startsWith("/api/v1/payments/")) {
            return paymentUrl;
        }
        if ("/api/v1/reconciliation".equals(path) || path.startsWith("/api/v1/transactions/")) {
            return ledgerUrl;
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Route not found");
    }

    private void copyRequestHeaders(HttpServletRequest request, HttpHeaders headers) {
        var names = request.getHeaderNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (HOP_BY_HOP_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            var values = request.getHeaders(name);
            while (values.hasMoreElements()) {
                headers.add(name, values.nextElement());
            }
        }
    }
}
