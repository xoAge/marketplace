package io.github.xoage.marketplace.order.order;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

@Embeddable
public class OrderItemId implements Serializable {

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "product_id")
    private UUID productId;

    protected OrderItemId() {
    }

    public OrderItemId(UUID orderId, UUID productId) {
        this.orderId = orderId;
        this.productId = productId;
    }

    public UUID getOrderId() { return orderId; }
    public UUID getProductId() { return productId; }

    @Override
    public boolean equals(Object o) {
        return o instanceof OrderItemId other
                && orderId.equals(other.orderId)
                && productId.equals(other.productId);
    }

    @Override
    public int hashCode() {
        return 31 * orderId.hashCode() + productId.hashCode();
    }
}
