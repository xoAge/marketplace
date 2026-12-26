package io.github.xoage.marketplace.order.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record OrderResponse(UUID id, UUID customerId, OrderStatus status, BigDecimal totalAmount,
                            String currency, List<Item> items, Instant createdAt, Instant updatedAt) {

    public record Item(UUID productId, int quantity, BigDecimal unitPrice) {
    }

    static OrderResponse from(Order o, List<OrderItem> items) {
        List<Item> lines = items.stream()
                .sorted(Comparator.comparing(i -> i.getId().getProductId()))
                .map(i -> new Item(i.getId().getProductId(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        return new OrderResponse(o.getId(), o.getCustomerId(), o.getStatus(), o.getTotalAmount(),
                o.getCurrency(), lines, o.getCreatedAt(), o.getUpdatedAt());
    }
}
