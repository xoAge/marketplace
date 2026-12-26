package io.github.xoage.marketplace.order.order;

import io.github.xoage.marketplace.order.messaging.MessageType;
import io.github.xoage.marketplace.order.messaging.Messages;
import io.github.xoage.marketplace.order.messaging.Topics;
import io.github.xoage.marketplace.order.outbox.OutboxWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OutboxWriter outbox;
    private final Clock clock;

    public OrderService(OrderRepository orders, OrderItemRepository items, OutboxWriter outbox, Clock clock) {
        this.orders = orders;
        this.items = items;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Заказ, позиции и команда ReserveStock фиксируются одной транзакцией.*/
    @Transactional
    public UUID create(CreateOrderRequest request) {
        Map<UUID, CreateOrderRequest.Item> lines = merge(request.items());
        BigDecimal total = lines.values().stream()
                .map(i -> i.unitPrice().multiply(BigDecimal.valueOf(i.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.UNNECESSARY);

        UUID id = UUID.randomUUID();
        orders.insertNew(id, request.customerId(), total, request.currency(), clock.instant());
        lines.values().forEach(i -> items.insert(id, i.productId(), i.quantity(), i.unitPrice()));

        List<Messages.Item> reserveItems = lines.values().stream()
                .map(i -> new Messages.Item(i.productId(), i.quantity()))
                .toList();
        outbox.write(Topics.INVENTORY_COMMANDS, MessageType.RESERVE_STOCK, id,
                new Messages.ReserveStock(id, reserveItems));
        return id;
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id) {
        Order order = orders.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
        return OrderResponse.from(order, items.findByIdOrderId(id));
    }

    /** Дубли склеиваются, как в inventory.*/
    private static Map<UUID, CreateOrderRequest.Item> merge(List<CreateOrderRequest.Item> list) {
        Map<UUID, CreateOrderRequest.Item> merged = new TreeMap<>();
        for (CreateOrderRequest.Item item : list) {
            merged.merge(item.productId(), item, (a, b) -> {
                if (a.unitPrice().compareTo(b.unitPrice()) != 0) {
                    throw new InvalidOrderException(
                            "Для товара %s указаны разные цены".formatted(a.productId()));
                }
                return new CreateOrderRequest.Item(a.productId(), a.quantity() + b.quantity(), a.unitPrice());
            });
        }
        return merged;
    }
}
