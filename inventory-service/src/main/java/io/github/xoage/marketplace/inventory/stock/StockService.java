package io.github.xoage.marketplace.inventory.stock;

import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.common.InventoryException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockService {

    private final StockRepository stocks;

    public StockService(StockRepository stocks) {
        this.stocks = stocks;
    }

    @Transactional(readOnly = true)
    public Stock get(UUID productId) {
        return stocks.findById(productId).orElseThrow(() -> notFound(productId));
    }

    /** Демонстрационная админская операция задать абсолютный total */
    @Transactional
    public Stock setTotal(UUID productId, int total) {
        if (total < 0) {
            throw new InventoryException(ErrorCode.VALIDATION_FAILED, "total не может быть отрицательным");
        }
        if (stocks.upsertTotal(productId, total) == 0) {
            throw new InventoryException(ErrorCode.STOCK_BELOW_RESERVED,
                    "Нельзя установить total=%d: зарезервировано больше".formatted(total));
        }
        // Чтение после записи в той же транзакции: строка под нашей блокировкой, ответ согласован.
        return stocks.findById(productId).orElseThrow();
    }

    /** Часть чужой транзакции: откат резерва должен откатить и остатки. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(UUID productId, int quantity) {
        if (stocks.tryReserve(productId, quantity) == 1) {
            return;
        }
        // Диагностика ПОСЛЕ неудачной записи
        Stock stock = stocks.findById(productId).orElseThrow(() -> notFound(productId));
        throw new InventoryException(ErrorCode.INSUFFICIENT_STOCK,
                "Товар %s: доступно %d, требуется %d".formatted(productId, stock.available(), quantity));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void release(UUID productId, int quantity) {
        if (stocks.tryRelease(productId, quantity) == 0) {
            throw invariantBroken(productId, quantity);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void commit(UUID productId, int quantity) {
        if (stocks.tryCommit(productId, quantity) == 0) {
            throw invariantBroken(productId, quantity);
        }
    }

    private static InventoryException notFound(UUID productId) {
        return new InventoryException(ErrorCode.PRODUCT_NOT_FOUND, "Товар %s не найден".formatted(productId));
    }

    /** Сюда попадаем только при повреждённых данных: резерв был, а reserved меньше. Откатываем всё. */
    private static IllegalStateException invariantBroken(UUID productId, int quantity) {
        return new IllegalStateException(
                "Нарушен инвариант: у товара %s reserved меньше %d".formatted(productId, quantity));
    }
}