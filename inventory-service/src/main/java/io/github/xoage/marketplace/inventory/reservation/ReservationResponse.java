package io.github.xoage.marketplace.inventory.reservation;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record ReservationResponse(UUID id, UUID orderId, ReservationStatus status,
                                  Instant expiresAt, List<Item> items) {

    public record Item(UUID productId, int quantity) {
    }

    static ReservationResponse from(Reservation r) {
        List<Item> items = r.getItems().stream()
                .sorted(Comparator.comparing(ReservationItem::productId))
                .map(i -> new Item(i.productId(), i.quantity()))
                .toList();
        return new ReservationResponse(r.getId(), r.getOrderId(), r.getStatus(), r.getExpiresAt(), items);
    }
}