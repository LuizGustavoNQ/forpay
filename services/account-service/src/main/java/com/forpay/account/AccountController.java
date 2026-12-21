package com.forpay.account;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/accounts")
@CrossOrigin(
        origins = "http://localhost:8080",
        allowedHeaders = {"Authorization", "Content-Type", "Idempotency-Key"})
class AccountController {
    record NewAccount(String name) {}

    private final AccountService accounts;

    AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    ResponseEntity<AccountService.AccountView> create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key,
            @RequestBody NewAccount body) {
        UUID ownerId = ownerId(jwt);
        if (key.isBlank() || key.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key");
        }
        if (body == null || body.name() == null || body.name().isBlank() || body.name().length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name must have 1 to 80 characters");
        }
        AccountService.CreateResult result = accounts.create(ownerId, key, body.name().strip());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.account());
    }

    @GetMapping
    List<AccountService.AccountView> list(@AuthenticationPrincipal Jwt jwt) {
        return accounts.list(ownerId(jwt));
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
