package io.github.xoage.marketplace.inventory.stock;

import java.util.UUID;

public record StockResponse(UUID productId, int total, int reserved, int available) {

    static StockResponse from(Stock s) {
        return new StockResponse(s.getProductId(), s.getTotal(), s.getReserved(), s.available());
    }
}
