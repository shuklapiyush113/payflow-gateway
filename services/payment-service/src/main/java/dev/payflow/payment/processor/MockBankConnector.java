package dev.payflow.payment.processor;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import dev.payflow.payment.domain.Money;
import dev.payflow.payment.domain.PaymentMethod;

/**
 * Deterministic stand-in for a bank, driven by magic sources (like Stripe test cards):
 * <ul>
 *   <li>source containing {@code decline} → declined, {@code insufficient_funds}</li>
 *   <li>source containing {@code unavailable} → {@link BankUnavailableException}, nothing recorded</li>
 *   <li>source containing {@code timeout} → approved at the bank, but the answer is lost
 *       ({@link BankTimeoutException})</li>
 *   <li>source containing {@code lost} → the request never reaches the bank ({@link BankTimeoutException})</li>
 *   <li>anything else → approved</li>
 * </ul>
 * Outcomes are stored in Postgres so every replica sees the same answer after a timeout or restart.
 * This is a durable simulator for the demo, not an acquiring-bank integration.
 */
@Component
public class MockBankConnector implements BankConnector {

    private final JdbcClient jdbc;

    public MockBankConnector(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public BankResponse authorize(UUID reference, PaymentMethod method, String source, Money amount) {
        if (source.contains("unavailable")) {
            throw new BankUnavailableException("mock bank is unavailable");
        }
        if (source.contains("lost")) {
            throw new BankTimeoutException("mock bank did not answer");
        }
        // The unique reference makes resends idempotent across replicas and restarts.
        boolean declined = source.contains("decline");
        jdbc.sql("""
                        insert into mock_bank_authorizations (reference, approved, bank_reference, decline_reason)
                        values (?, ?, ?, ?)
                        on conflict (reference) do nothing
                        """)
                .params(reference, !declined, declined ? null : "bank_" + UUID.randomUUID(),
                        declined ? "insufficient_funds" : null)
                .update();
        BankResponse response = lookup(reference).orElseThrow();
        if (source.contains("timeout")) {
            throw new BankTimeoutException("mock bank approved but the answer was lost");
        }
        return response;
    }

    @Override
    public Optional<BankResponse> lookup(UUID reference) {
        return jdbc.sql("""
                        select approved, bank_reference, decline_reason
                        from mock_bank_authorizations where reference = ?
                        """)
                .param(reference)
                .query((rs, rowNum) -> new BankResponse(rs.getBoolean("approved"),
                        rs.getString("bank_reference"), rs.getString("decline_reason")))
                .optional();
    }
}
