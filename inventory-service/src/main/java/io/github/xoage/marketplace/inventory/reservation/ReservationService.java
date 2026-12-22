package io.github.xoage.marketplace.inventory.reservation;

import static java.util.stream.Collectors.toMap;

import io.github.xoage.marketplace.inventory.messaging.MessageType;
import io.github.xoage.marketplace.inventory.messaging.Messages;
import io.github.xoage.marketplace.inventory.messaging.Topics;
import io.github.xoage.marketplace.inventory.outbox.OutboxWriter;
import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.common.InventoryException;
import io.github.xoage.marketplace.inventory.stock.StockService;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {

    /** Единый порядок блокировки остатков для reserve, confirm и release. Менять только везде сразу */
    static final Comparator<UUID> LOCK_ORDER = Comparator.naturalOrder();

    private final ReservationRepository reservations;
    private final StockService stockService;
    private final ReservationProperties props;
    private final Clock clock;
    private final OutboxWriter outbox;

    public ReservationService(ReservationRepository reservations, StockService stockService,
                              ReservationProperties props, Clock clock, OutboxWriter outbox) {
        this.reservations = reservations;
        this.stockService = stockService;
        this.props = props;
        this.clock = clock;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public Reservation get(UUID id) {
        return load(id);
    }

    @Transactional(readOnly = true)
    public List<UUID> findExpiredIds(int limit) {
        return reservations.findExpiredIds(clock.instant(), limit);
    }

    /**
     * Снять один просроченный резерв в своей транзакции.
     * false = резерв достался другому или уже не просрочен
     */
    @Transactional
    public boolean expire(UUID id) {
        Instant now = clock.instant();
        if (reservations.lockExpired(id, now).isEmpty()) {
            return false;
        }
        if (reservations.markExpired(id, now) == 0) {
            throw new IllegalStateException("Резерв %s не перешёл в EXPIRED под блокировкой".formatted(id));
        }
        Reservation reservation = load(id);
        for (ReservationItem item : inLockOrder(reservation)) {
            stockService.release(item.productId(), item.quantity());
        }
        outbox.write(Topics.INVENTORY_EVENTS, MessageType.STOCK_EXPIRED,
                reservation.getOrderId(), new Messages.StockExpired(reservation.getOrderId()));
        return true;
    }

    @Transactional
    public ReservationResult reserve(ReserveCommand cmd) {
        Map<UUID, Integer> wanted = normalize(cmd.lines());

        UUID id = UUID.randomUUID();
        Instant now = clock.instant();

        if (reservations.insertIfAbsent(id, cmd.orderId(), now.plus(props.ttl()), now) == 0) {
            return new ReservationResult(replay(cmd.orderId(), wanted), false);
        }

        wanted.forEach((productId, quantity) -> {
            stockService.reserve(productId, quantity);
            reservations.insertItem(id, productId, quantity);
        });

        return new ReservationResult(reservations.findById(id).orElseThrow(), true);
    }

    /** Подтвердить: товар списывается. */
    @Transactional
    public Reservation confirm(UUID id) {
        if (reservations.markConfirmed(id, clock.instant()) == 1) {
            Reservation reservation = load(id);
            for (ReservationItem item : inLockOrder(reservation)) {
                stockService.commit(item.productId(), item.quantity());
            }
            return reservation;
        }
        Reservation current = load(id);
        return switch (current.getStatus()) {
            case CONFIRMED -> current;
            case RESERVED, EXPIRED -> throw new InventoryException(ErrorCode.RESERVATION_EXPIRED,
                    "Срок резерва %s истёк".formatted(id));
            case RELEASED -> throw new InventoryException(ErrorCode.INVALID_RESERVATION_STATE,
                    "Резерв %s уже освобождён".formatted(id));
        };
    }

    /** Освободить: товар возвращается в доступный остаток. Повтор для RELEASED и EXPIRED безопасен. */
    @Transactional
    public Reservation release(UUID id) {
        if (reservations.markReleased(id, clock.instant()) == 1) {
            Reservation reservation = load(id);
            for (ReservationItem item : inLockOrder(reservation)) {
                stockService.release(item.productId(), item.quantity());
            }
            return reservation;
        }
        Reservation current = load(id);
        return switch (current.getStatus()) {
            case RELEASED, EXPIRED -> current;
            case CONFIRMED -> throw new InventoryException(ErrorCode.INVALID_RESERVATION_STATE,
                    "Резерв %s уже подтверждён".formatted(id));
            case RESERVED -> throw new IllegalStateException(
                    "Резерв %s остался RESERVED после неудачного перехода".formatted(id));
        };
    }

    private Reservation load(UUID id) {
        return reservations.findById(id).orElseThrow(() -> new InventoryException(
                ErrorCode.RESERVATION_NOT_FOUND, "Резерв %s не найден".formatted(id)));
    }

    private static List<ReservationItem> inLockOrder(Reservation reservation) {
        return reservation.getItems().stream()
                .sorted(Comparator.comparing(ReservationItem::productId, LOCK_ORDER))
                .toList();
    }

    private Reservation replay(UUID orderId, Map<UUID, Integer> wanted) {
        Reservation existing = reservations.findByOrderId(orderId)
                .orElseThrow(() -> new IllegalStateException(
                        "Резерв заказа %s не найден после конфликта".formatted(orderId)));
        Map<UUID, Integer> had = existing.getItems().stream()
                .collect(toMap(ReservationItem::productId, ReservationItem::quantity));
        if (!had.equals(wanted)) {
            throw new InventoryException(ErrorCode.ORDER_ALREADY_RESERVED,
                    "Для заказа %s уже есть резерв с другим составом".formatted(orderId));
        }
        return existing;
    }

    private static Map<UUID, Integer> normalize(List<ReserveCommand.Line> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new InventoryException(ErrorCode.VALIDATION_FAILED, "Список позиций пуст");
        }
        Map<UUID, Integer> merged = new TreeMap<>(LOCK_ORDER);
        for (ReserveCommand.Line line : lines) {
            if (line.quantity() <= 0) {
                throw new InventoryException(ErrorCode.VALIDATION_FAILED, "quantity должен быть > 0");
            }
            merged.merge(line.productId(), line.quantity(), Math::addExact);
        }
        return merged;
    }
}
