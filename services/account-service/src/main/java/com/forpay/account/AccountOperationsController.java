package com.forpay.account;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class AccountOperationsController {
    record Deposit(UUID accountId, BigDecimal amount) {}

    private final AccountService accounts;

    AccountOperationsController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/accounts/{id}/statement")
    List<Map<String, Object>> statement(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return accounts.statement(ownerId(jwt), id);
    }

    @PostMapping("/deposits")
    Map<String, UUID> deposit(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key,
            @RequestBody Deposit body) {
        if (body == null || body.accountId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Account is required");
        }
        return Map.of("transactionId", accounts.deposit(ownerId(jwt), body.accountId(), key, body.amount()));
    }

    private UUID ownerId(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid user identity");
        }
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid user identity", exception);
        }
    }
}
