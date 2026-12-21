package com.forpay.payment;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/payments")
@CrossOrigin(
        origins = "http://localhost:8080",
        allowedHeaders = {"Authorization", "Content-Type", "Idempotency-Key"})
class PaymentController {
    record Transfer(UUID fromAccountId, UUID toAccountId, BigDecimal amount) {}

    private final PaymentService payments;

    PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @PostMapping("/transfers")
    ResponseEntity<PaymentService.PaymentView> transfer(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key,
            @RequestBody Transfer body) {
        PaymentService.Outcome outcome =
                payments.transfer(ownerId(jwt), key, body.fromAccountId(), body.toAccountId(), body.amount());
        return ResponseEntity.status(outcome.httpStatus()).body(outcome.payment());
    }

    @GetMapping("/{id}")
    PaymentService.PaymentView get(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id) {
        return payments.get(ownerId(jwt), id);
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
