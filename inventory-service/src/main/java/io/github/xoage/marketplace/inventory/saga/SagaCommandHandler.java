package io.github.xoage.marketplace.inventory.saga;

import io.github.xoage.marketplace.inventory.common.InventoryException;
import io.github.xoage.marketplace.inventory.messaging.MessageType;
import io.github.xoage.marketplace.inventory.messaging.Messages;
import io.github.xoage.marketplace.inventory.messaging.Topics;
import io.github.xoage.marketplace.inventory.outbox.OutboxWriter;
import io.github.xoage.marketplace.inventory.reservation.Reservation;
import io.github.xoage.marketplace.inventory.reservation.ReservationRepository;
import io.github.xoage.marketplace.inventory.reservation.ReservationService;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class SagaCommandHandler {

    private record Reply(String type, Object payload) {
    }

    private final ReservationService reservations;
    private final ReservationRepository reservationRepository;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;

    public SagaCommandHandler(ReservationService reservations,
                              ReservationRepository reservationRepository,
                              OutboxWriter outbox,
                              TransactionTemplate tx) {
        this.reservations = reservations;
        this.reservationRepository = reservationRepository;
        this.outbox = outbox;
        this.tx = tx;
    }

    public void reserve(Messages.ReserveStock cmd) {
        UUID orderId = cmd.orderId();
        execute(orderId, () -> {
            Reservation r = reservations.reserve(toCommand(cmd)).reservation();
            return switch (r.getStatus()) {
                case RESERVED, CONFIRMED -> new Reply(MessageType.STOCK_RESERVED,
                        new Messages.StockReserved(orderId, r.getId()));
                case RELEASED, EXPIRED -> new Reply(MessageType.STOCK_REJECTED,
                        new Messages.StockRejected(orderId, "RESERVATION_NOT_ACTIVE"));
            };
        }, e -> new Reply(MessageType.STOCK_REJECTED,
                new Messages.StockRejected(orderId, e.code().name())));
    }

    public void confirm(Messages.ConfirmStock cmd) {
        UUID orderId = cmd.orderId();
        execute(orderId, () -> {
            Optional<Reservation> found = reservationRepository.findByOrderId(orderId);
            if (found.isEmpty()) {
                return new Reply(MessageType.STOCK_CONFIRM_FAILED,
                        new Messages.StockConfirmFailed(orderId, "RESERVATION_NOT_FOUND"));
            }
            reservations.confirm(found.get().getId());
            return new Reply(MessageType.STOCK_CONFIRMED, new Messages.StockConfirmed(orderId));
        }, e -> new Reply(MessageType.STOCK_CONFIRM_FAILED,
                new Messages.StockConfirmFailed(orderId, e.code().name())));
    }

    public void release(Messages.ReleaseStock cmd) {
        UUID orderId = cmd.orderId();
        execute(orderId, () -> {
            reservationRepository.findByOrderId(orderId)
                    .ifPresent(r -> reservations.release(r.getId()));
            // Резерва нет или он уже снят
            return new Reply(MessageType.STOCK_RELEASED, new Messages.StockReleased(orderId));
        }, e -> {
            // команда уйдёт в DLT.
            throw e;
        });
    }

    /**
     * Первая транзакция: действие и успешный ответ. Если действие бросило InventoryException,
     * она откатывается целиком, а ответ-отказ пишется во второй транзакции.
     */
    private void execute(UUID orderId, Supplier<Reply> action, Function<InventoryException, Reply> onFailure) {
        try {
            tx.executeWithoutResult(status -> write(orderId, action.get()));
        } catch (InventoryException e) {
            Reply failure = onFailure.apply(e);
            tx.executeWithoutResult(status -> write(orderId, failure));
        }
    }

    private void write(UUID orderId, Reply reply) {
        outbox.write(Topics.INVENTORY_EVENTS, reply.type(), orderId, reply.payload());
    }

    private ReserveCommand toCommand(Messages.ReserveStock cmd) {
        return new ReserveCommand(cmd.orderId(),
                cmd.items().stream()
                        .map(i -> new ReserveCommand.Line(i.productId(), i.quantity()))
                        .toList());
    }
}
