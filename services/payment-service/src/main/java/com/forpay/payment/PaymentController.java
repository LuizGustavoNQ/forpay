package com.forpay.payment;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
@CrossOrigin(
        origins = "http://localhost:8080",
        allowedHeaders = {"Content-Type", "Idempotency-Key", "X-ForPay-Owner"})
class PaymentController {
    record Transfer(UUID fromAccountId, UUID toAccountId, BigDecimal amount) {}

    private final PaymentService payments;

    PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @PostMapping("/transfers")
    ResponseEntity<PaymentService.PaymentView> transfer(
            @RequestHeader("X-ForPay-Owner") UUID ownerId,
            @RequestHeader("Idempotency-Key") String key,
            @RequestBody Transfer body) {
        PaymentService.Outcome outcome =
                payments.transfer(ownerId, key, body.fromAccountId(), body.toAccountId(), body.amount());
        return ResponseEntity.status(outcome.httpStatus()).body(outcome.payment());
    }

    @GetMapping("/{id}")
    PaymentService.PaymentView get(
            @RequestHeader("X-ForPay-Owner") UUID ownerId,
            @PathVariable UUID id) {
        return payments.get(ownerId, id);
    }
}
