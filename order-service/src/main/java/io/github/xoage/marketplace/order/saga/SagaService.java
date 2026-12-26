package io.github.xoage.marketplace.order.saga;

import io.github.xoage.marketplace.order.order.Order;
import io.github.xoage.marketplace.order.order.OrderRepository;
import io.github.xoage.marketplace.order.order.OrderStatus;
import io.github.xoage.marketplace.order.outbox.OutboxWriter;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SagaService {

    private static final Logger log = LoggerFactory.getLogger(SagaService.class);

    private final SagaReducer reducer = new SagaReducer();
    private final OrderRepository orders;
    private final OutboxWriter outbox;
    private final Clock clock;

    public SagaService(OrderRepository orders, OutboxWriter outbox, Clock clock) {
        this.orders = orders;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Смена состояния и следующие команды: одна транзакция.*/
    @Transactional
    public void handle(UUID orderId, String messageType) {
        Order order = orders.findById(orderId).orElse(null);
        if (order == null) {
            log.warn("Ответ {} для неизвестного заказа {}, пропуск", messageType, orderId);
            return;
        }
        SagaReducer.Decision decision = reducer.decide(order, messageType);
        if (decision.isIgnored()) {
            return;
        }
        if (decision.next() != null) {
            OrderStatus from = order.getStatus();
            if (!from.canTransitionTo(decision.next())) {
                throw new IllegalStateException(
                        "Недопустимый переход %s -> %s для заказа %s".formatted(from, decision.next(), orderId));
            }
            if (orders.transition(orderId, from.name(), decision.next().name(), clock.instant()) == 0) {
                return; // тот же ответ уже обработала другая транзакция
            }
        }
        for (SagaReducer.Command command : decision.commands()) {
            outbox.write(command.topic(), command.type(), orderId, command.payload());
        }
    }
}
