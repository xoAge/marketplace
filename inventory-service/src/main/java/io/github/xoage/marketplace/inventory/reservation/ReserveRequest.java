package io.github.xoage.marketplace.inventory.reservation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record ReserveRequest(
        @NotNull UUID orderId,
        @NotEmpty @Size(max = 50) List<@Valid Item> items) {

    public record Item(@NotNull UUID productId, @Min(1) @Max(10_000) int quantity) {
    }

    ReserveCommand toCommand() {
        return new ReserveCommand(orderId,
                items.stream().map(i -> new ReserveCommand.Line(i.productId(), i.quantity())).toList());
    }
}