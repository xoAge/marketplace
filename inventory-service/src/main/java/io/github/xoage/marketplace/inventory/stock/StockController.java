package io.github.xoage.marketplace.inventory.stock;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Демонстрационный админский API остатков. После Keycloak доступен только администратору */
@RestController
@RequestMapping("/api/v1/products/{productId}/stock")
class StockController {

    private final StockService stockService;

    StockController(StockService stockService) {
        this.stockService = stockService;
    }

    @PutMapping
    StockResponse set(@PathVariable UUID productId, @Valid @RequestBody SetStockRequest request) {
        return StockResponse.from(stockService.setTotal(productId, request.total()));
    }

    @GetMapping
    StockResponse get(@PathVariable UUID productId) {
        return StockResponse.from(stockService.get(productId));
    }
}
