package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.reservation.ReservationResult;
import io.github.xoage.marketplace.inventory.reservation.ReservationService;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand.Line;
import io.github.xoage.marketplace.inventory.stock.StockService;
import io.github.xoage.marketplace.inventory.support.Attempt;
import io.github.xoage.marketplace.inventory.support.ConcurrentRunner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ReservationConcurrencyTest extends AbstractConcurrencyTest {

    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    @Autowired ReservationService reservations;
    @Autowired StockService stockService;

    @Test
    void hundredThreadsCompeteForTenUnits() {
        stockService.setTotal(A, 10);

        List<Attempt<UUID>> attempts = ConcurrentRunner.runAll(100, i -> () -> reserveNew(List.of(new Line(A, 1))));

        assertThat(successes(attempts)).isEqualTo(10);
        assertOnlyFailures(attempts, ErrorCode.INSUFFICIENT_STOCK);
        assertThat(reserved(A)).isEqualTo(10);
        assertThat(countByStatus("RESERVED")).isEqualTo(10);
    }

    @Test
    void largerOrdersNeverLeaveAPartialRemainder() {
        // 100 заказов по 3 штуки на 10 единиц: влезет ровно 3 заказа, 1 штука остаётся свободной
        stockService.setTotal(A, 10);

        List<Attempt<UUID>> attempts = ConcurrentRunner.runAll(100, i -> () -> reserveNew(List.of(new Line(A, 3))));

        assertThat(successes(attempts)).isEqualTo(3);
        assertOnlyFailures(attempts, ErrorCode.INSUFFICIENT_STOCK);
        assertThat(reserved(A)).isEqualTo(9);
    }

    @Test
    void hundredThreadsWithSameOrderCreateOneReservation() {
        stockService.setTotal(A, 10);
        UUID order = UUID.randomUUID();

        List<Attempt<ReservationResult>> attempts = ConcurrentRunner.runAll(100,
                i -> () -> reservations.reserve(new ReserveCommand(order, List.of(new Line(A, 2)))));

        assertThat(attempts).allMatch(Attempt::ok);
        assertThat(attempts.stream().filter(a -> a.value().created()).count()).isEqualTo(1);
        assertThat(attempts.stream().map(a -> a.value().reservation().getId()).distinct().toList()).hasSize(1);
        assertThat(reserved(A)).isEqualTo(2);
        assertThat(countByStatus("RESERVED")).isEqualTo(1);
    }

    @Test
    void sameOrderWithDifferentLinesHasSingleWinner() {
        stockService.setTotal(A, 10);
        UUID order = UUID.randomUUID();

        List<Attempt<ReservationResult>> attempts = ConcurrentRunner.runAll(60,
                i -> () -> reservations.reserve(new ReserveCommand(order, List.of(new Line(A, i % 2 == 0 ? 2 : 3)))));

        assertOnlyFailures(attempts, ErrorCode.ORDER_ALREADY_RESERVED);
        List<Integer> winnerQuantities = attempts.stream().filter(Attempt::ok)
                .map(a -> a.value().reservation().getItems().get(0).quantity()).distinct().toList();
        assertThat(winnerQuantities).hasSize(1);
        assertThat(reserved(A)).isEqualTo(winnerQuantities.get(0));
        assertThat(countByStatus("RESERVED")).isEqualTo(1);
    }

    @Test
    void oppositeProductOrderDoesNotDeadlock() {
        stockService.setTotal(A, 100);
        stockService.setTotal(B, 100);

        // Половина запросов перечисляет товары как A,B, половина как B,A. Сервис сортирует, поэтому дедлока нет
        List<Attempt<UUID>> attempts = ConcurrentRunner.runAll(60, i -> () -> reserveNew(i % 2 == 0
                ? List.of(new Line(A, 1), new Line(B, 1))
                : List.of(new Line(B, 1), new Line(A, 1))));

        assertThat(attempts).allMatch(Attempt::ok);
        assertThat(reserved(A)).isEqualTo(60);
        assertThat(reserved(B)).isEqualTo(60);
    }

    @Test
    void randomOperationsKeepInvariants() {
        List<UUID> products = List.of(A, B, C);
        products.forEach(p -> stockService.setTotal(p, 50));

        // План строим заранее и с фиксированным seed: набор операций повторяем, чередование потоков нет
        Random random = new Random(42);
        List<Callable<UUID>> tasks = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            List<UUID> shuffled = new ArrayList<>(products);
            Collections.shuffle(shuffled, random);
            List<Line> lines = shuffled.subList(0, 1 + random.nextInt(3)).stream()
                    .map(p -> new Line(p, 1 + random.nextInt(3))).toList();
            int action = random.nextInt(3); // 0 оставить, 1 подтвердить, 2 освободить
            tasks.add(() -> {
                UUID id = reserveNew(lines);
                switch (action) {
                    case 1 -> reservations.confirm(id);
                    case 2 -> reservations.release(id);
                    default -> { }
                }
                return id;
            });
        }

        List<Attempt<UUID>> attempts = ConcurrentRunner.runAll(tasks);

        assertOnlyFailures(attempts, ErrorCode.INSUFFICIENT_STOCK);
        assertThat(successes(attempts)).isPositive();
        for (UUID product : products) {
            // Списанное по confirm и оставшееся в total вместе дают исходные 50
            assertThat(total(product) + confirmedQuantity(product)).isEqualTo(50);
        }
    }

    private UUID reserveNew(List<Line> lines) {
        return reservations.reserve(new ReserveCommand(UUID.randomUUID(), lines)).reservation().getId();
    }
}