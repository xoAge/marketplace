package io.github.xoage.marketplace.inventory.messaging;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class Messages {

    public record Item(UUID productId, int quantity) {
    }

    // комманды
    public record ReserveStock(UUID orderId, List<Item> items) {
    }

    public record ConfirmStock(UUID orderId) {
    }

    public record ReleaseStock(UUID orderId) {
    }

    public record ChargePayment(UUID orderId, UUID customerId, BigDecimal amount, String currency) {
    }

    public record RefundPayment(UUID orderId) {
    }
    //ответы
    public record StockReserved(UUID orderId, UUID reservationId) {
    }

    public record StockRejected(UUID orderId, String code) {
    }

    public record StockConfirmed(UUID orderId) {
    }

    public record StockConfirmFailed(UUID orderId, String code) {
    }

    public record StockReleased(UUID orderId) {
    }

    public record StockExpired(UUID orderId) {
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
