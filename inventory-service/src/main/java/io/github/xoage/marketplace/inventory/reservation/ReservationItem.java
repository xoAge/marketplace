package io.github.xoage.marketplace.inventory.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record ReservationItem(
        @Column(name = "product_id") java.util.UUID productId,
        @Column(name = "quantity") int quantity) {
}