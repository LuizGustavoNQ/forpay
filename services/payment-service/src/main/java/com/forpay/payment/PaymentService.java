package com.forpay.payment;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
class PaymentService {
    record PaymentView(UUID id, String status, UUID ledgerTransactionId, String failureReason) {}
    record Outcome(HttpStatusCode httpStatus, PaymentView payment) {}

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");
    private final JdbcClient db;
    private final AccountClient accounts;
    private final LedgerClient ledger;

    PaymentService(JdbcClient db, AccountClient accounts, LedgerClient ledger) {
        this.db = db;
        this.accounts = accounts;
        this.ledger = ledger;
    }

    Outcome transfer(UUID ownerId, String key, UUID from, UUID to, BigDecimal amount) {
        validate(ownerId, key, from, to, amount);
        PaymentRecord payment = recordOrLoad(ownerId, key, from, to, amount);
        Outcome existing = terminalOutcome(payment);
        if (existing != null) {
            return existing;
        }

        if ("CREATED".equals(payment.status())) {
            AccountClient.Account source = accounts.find(from).orElse(null);
            AccountClient.Account destination = accounts.find(to).orElse(null);
            boolean ownsSource = source != null
                    && ownerId.equals(source.ownerId())
                    && "ACTIVE".equals(source.status());
            boolean validDestination = destination != null
                    && ownerId.equals(destination.ownerId())
                    && "ACTIVE".equals(destination.status());
            if (!ownsSource || !validDestination) {
                reject(payment.id(), HttpStatus.NOT_FOUND, "Account not found");
                return terminalOutcome(load(payment.id(), ownerId));
            }
            db.sql("""
                    UPDATE payment_transaction
                    SET status = 'PROCESSING', updated_at = now()
                    WHERE id = ? AND status = 'CREATED'""")
                    .params(payment.id())
                    .update();
            payment = load(payment.id(), ownerId);
            existing = terminalOutcome(payment);
            if (existing != null) {
                return existing;
            }
        }

        try {
            UUID ledgerTransactionId = ledger.postTransfer(
                    payment.id(), new LedgerClient.Transfer(from, to, amount));
            db.sql("""
                    UPDATE payment_transaction
                    SET status = 'COMPLETED', ledger_transaction_id = ?, updated_at = now()
                    WHERE id = ? AND status = 'PROCESSING'""")
                    .params(ledgerTransactionId, payment.id())
                    .update();
            return new Outcome(HttpStatus.OK, toView(load(payment.id(), ownerId)));
        } catch (RestClientResponseException exception) {
            HttpStatusCode status = exception.getStatusCode();
            if (isPermanentRejection(status)) {
                reject(payment.id(), status, "Ledger rejected transfer (HTTP " + status.value() + ")");
                return terminalOutcome(load(payment.id(), ownerId));
            }
            return processing(payment.id(), ownerId);
        } catch (ResourceAccessException exception) {
            return processing(payment.id(), ownerId);
        }
    }

    PaymentView get(UUID ownerId, UUID paymentId) {
        List<Map<String, Object>> rows = db.sql("""
                SELECT id, status, ledger_transaction_id, failure_reason, failure_status
                FROM payment_transaction WHERE id = ? AND owner_id = ?""")
                .params(paymentId, ownerId)
                .query()
                .listOfRows();
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found");
        }
        return toView(record(rows.getFirst()));
    }

    private PaymentRecord recordOrLoad(UUID ownerId, String key, UUID from, UUID to, BigDecimal amount) {
        UUID proposedId = UUID.randomUUID();
        db.sql("""
                INSERT INTO payment_transaction
                  (id, owner_id, idempotency_key, from_account_id, to_account_id, amount, status)
                VALUES (?, ?, ?, ?, ?, ?, 'CREATED')
                ON CONFLICT (owner_id, idempotency_key) DO NOTHING""")
                .params(proposedId, ownerId, key, from, to, amount)
                .update();

        List<Map<String, Object>> rows = db.sql("""
                SELECT id, from_account_id, to_account_id, amount, status,
                       ledger_transaction_id, failure_reason, failure_status
                FROM payment_transaction WHERE owner_id = ? AND idempotency_key = ?""")
                .params(ownerId, key)
                .query()
                .listOfRows();
        if (rows.isEmpty()) {
            throw new IllegalStateException("Payment could not be loaded after insert");
        }
        PaymentRecord payment = record(rows.getFirst());
        if (!from.equals(payment.fromAccountId())
                || !to.equals(payment.toAccountId())
                || amount.compareTo(payment.amount()) != 0) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_CONTENT, "Idempotency key reused with another transfer");
        }
        return payment;
    }

    private PaymentRecord load(UUID paymentId, UUID ownerId) {
        List<Map<String, Object>> rows = db.sql("""
                SELECT id, from_account_id, to_account_id, amount, status,
                       ledger_transaction_id, failure_reason, failure_status
                FROM payment_transaction WHERE id = ? AND owner_id = ?""")
                .params(paymentId, ownerId)
                .query()
                .listOfRows();
        if (rows.isEmpty()) {
            throw new IllegalStateException("Payment disappeared during processing");
        }
        return record(rows.getFirst());
    }

    private PaymentRecord record(Map<String, Object> row) {
        return new PaymentRecord(
                (UUID) row.get("id"),
                (UUID) row.get("from_account_id"),
                (UUID) row.get("to_account_id"),
                (BigDecimal) row.get("amount"),
                (String) row.get("status"),
                (UUID) row.get("ledger_transaction_id"),
                (String) row.get("failure_reason"),
                (Integer) row.get("failure_status"));
    }

    private void reject(UUID paymentId, HttpStatusCode status, String reason) {
        db.sql("""
                UPDATE payment_transaction
                SET status = 'REJECTED', failure_status = ?, failure_reason = ?, updated_at = now()
                WHERE id = ? AND status IN ('CREATED', 'PROCESSING')""")
                .params(status.value(), reason, paymentId)
                .update();
    }

    private Outcome terminalOutcome(PaymentRecord payment) {
        if ("COMPLETED".equals(payment.status())) {
            return new Outcome(HttpStatus.OK, toView(payment));
        }
        if ("REJECTED".equals(payment.status())) {
            return new Outcome(HttpStatusCode.valueOf(payment.failureStatus()), toView(payment));
        }
        return null;
    }

    private Outcome processing(UUID paymentId, UUID ownerId) {
        return new Outcome(HttpStatus.ACCEPTED, toView(load(paymentId, ownerId)));
    }

    private PaymentView toView(PaymentRecord payment) {
        return new PaymentView(
                payment.id(), payment.status(), payment.ledgerTransactionId(), payment.failureReason());
    }

    private boolean isPermanentRejection(HttpStatusCode status) {
        return status.is4xxClientError() && status.value() != 408 && status.value() != 429;
    }

    private void validate(UUID ownerId, String key, UUID from, UUID to, BigDecimal amount) {
        if (ownerId == null || key == null || key.isBlank() || key.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid owner or Idempotency-Key");
        }
        if (from == null || to == null || from.equals(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Two different accounts are required");
        }
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid amount");
        }
    }

    private record PaymentRecord(
            UUID id,
            UUID fromAccountId,
            UUID toAccountId,
            BigDecimal amount,
            String status,
            UUID ledgerTransactionId,
            String failureReason,
            Integer failureStatus) {}
}
