package io.github.xoage.marketplace.inventory.reservation;

import static java.util.stream.Collectors.toMap;

import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.common.InventoryException;
import io.github.xoage.marketplace.inventory.stock.StockService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {

    private final ReservationRepository reservations;
    private final StockService stockService;
    private final ReservationProperties props;
    private final Clock clock;

    public ReservationService(ReservationRepository reservations, StockService stockService,
                              ReservationProperties props, Clock clock) {
        this.reservations = reservations;
        this.stockService = stockService;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public ReservationResult reserve(ReserveCommand cmd) {
        // Дубли склеены, порядок по возрастанию productId
        Map<UUID, Integer> wanted = normalize(cmd.lines());

        UUID id = UUID.randomUUID();
        Instant now = clock.instant();

        if (reservations.insertIfAbsent(id, cmd.orderId(), now.plus(props.ttl()), now) == 0) {
            return new ReservationResult(replay(cmd.orderId(), wanted), false);
        }

        // Любое исключение здесь откатит всё: и остатки, и строку резерва.
        wanted.forEach((productId, quantity) -> {
            stockService.reserve(productId, quantity);
            reservations.insertItem(id, productId, quantity);
        });

        return new ReservationResult(reservations.findById(id).orElseThrow(), true);
    }

    private Reservation replay(UUID orderId, Map<UUID, Integer> wanted) {
        Reservation existing = reservations.findByOrderId(orderId)
                .orElseThrow(() -> new IllegalStateException("Резерв заказа %s не найден после конфликта".formatted(orderId)));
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
        Map<UUID, Integer> merged = new TreeMap<>();
        for (ReserveCommand.Line line : lines) {
            if (line.quantity() <= 0) {
                throw new InventoryException(ErrorCode.VALIDATION_FAILED, "quantity должен быть > 0");
            }
            merged.merge(line.productId(), line.quantity(), Math::addExact);
        }
        return merged;
    }
}
