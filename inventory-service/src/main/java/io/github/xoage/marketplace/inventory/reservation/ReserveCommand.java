package io.github.xoage.marketplace.inventory.reservation;

import java.util.List;
import java.util.UUID;

public record ReserveCommand(UUID orderId, List<Line> lines) {
    public record Line(UUID productId, int quantity) {
    }
}
