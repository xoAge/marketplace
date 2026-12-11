package io.github.xoage.marketplace.inventory.reservation;

/** created=false означает повтор - вернули уже существующий резерв. */
public record ReservationResult(Reservation reservation, boolean created) {
}