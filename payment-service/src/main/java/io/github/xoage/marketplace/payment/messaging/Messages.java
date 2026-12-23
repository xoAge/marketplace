package io.github.xoage.marketplace.payment.messaging;

import java.math.BigDecimal;
import java.util.UUID;

public final class Messages {

    public record ChargePayment(UUID orderId, UUID customerId, BigDecimal amount, String currency) {
    }

    public record RefundPayment(UUID orderId) {
    }

    public record PaymentCharged(UUID orderId, UUID paymentId) {
    }

    public record PaymentFailed(UUID orderId, String code) {
    }

    public record PaymentRefunded(UUID orderId) {
    }

    private Messages() {
    }
}

