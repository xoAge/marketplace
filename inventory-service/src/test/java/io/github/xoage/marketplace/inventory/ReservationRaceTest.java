package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.reservation.ReservationExpirySweeper;
import io.github.xoage.marketplace.inventory.reservation.ReservationService;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand.Line;
import io.github.xoage.marketplace.inventory.stock.StockService;
import io.github.xoage.marketplace.inventory.support.Attempt;
import io.github.xoage.marketplace.inventory.support.ConcurrentRunner;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ReservationRaceTest extends AbstractConcurrencyTest {

    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @Autowired ReservationService reservations;
    @Autowired ReservationExpirySweeper sweeper;
    @Autowired StockService stockService;
    @Autowired Clock clock;

    @Test
    void confirmAndReleaseRaceHasExactlyOneWinner() {
        stockService.setTotal(A, 1000);

        for (int round = 0; round < 30; round++) {
            UUID id = reserveOne();

            List<Attempt<String>> results = ConcurrentRunner.runAll(List.<Callable<String>>of(
                    () -> { reservations.confirm(id); return "CONFIRMED"; },
                    () -> { reservations.release(id); return "RELEASED"; }));

            List<Attempt<String>> winners = results.stream().filter(Attempt::ok).toList();
            assertThat(winners).hasSize(1);
            assertOnlyFailures(results, ErrorCode.INVALID_RESERVATION_STATE);
            assertThat(status(id)).isEqualTo(winners.get(0).value());
        }

        assertThat(reserved(A)).isZero();
        assertThat(total(A) + confirmedQuantity(A)).isEqualTo(1000);
    }

    @Test
    void releaseExpireAndConfirmOnExpiredReservationReleaseStockOnce() {
        stockService.setTotal(A, 1000);

        for (int round = 0; round < 30; round++) {
            UUID id = reserveOne();
            age(id); // TTL истёк, но таймер ещё не снял резерв

            List<Attempt<String>> results = ConcurrentRunner.runAll(List.<Callable<String>>of(
                    () -> { reservations.confirm(id); return "confirm"; },
                    () -> { reservations.release(id); return "release"; },
                    () -> { sweeper.sweep(); return "sweep"; }));

            assertThat(results.get(0).ok()).as("confirm просроченного резерва").isFalse();
            assertThat(results.get(1).ok()).isTrue();
            assertThat(results.get(2).ok()).isTrue();
            assertOnlyFailures(results, ErrorCode.RESERVATION_EXPIRED, ErrorCode.INVALID_RESERVATION_STATE);
            assertThat(status(id)).isIn("RELEASED", "EXPIRED");

            assertThat(reserved(A)).isZero();
        }
    }

    @Test
    void confirmAndSweeperRaceAtTtlBoundaryLeavesConsistentState() {
        stockService.setTotal(A, 1000);

        for (int round = 0; round < 20; round++) {
            UUID id = reserveOne();
            // Граница считается по часам приложения, как и в guard-запросах: дрейф часов БД не влияет
            Instant deadline = clock.instant().plusMillis(30);
            jdbc.sql("UPDATE reservations SET expires_at = :t WHERE id = :id")
                    .param("t", Timestamp.from(deadline)).param("id", id).update();
            long confirmDelayMs = round * 3L; // 0..57 мс: часть подтверждений до границы, часть после

            List<Attempt<String>> results = ConcurrentRunner.runAll(List.<Callable<String>>of(
                    () -> { Thread.sleep(confirmDelayMs); reservations.confirm(id); return "confirm"; },
                    () -> {
                        while (clock.instant().isBefore(deadline.plusMillis(40))) {
                            sweeper.sweep();
                            Thread.sleep(2);
                        }
                        return "sweep";
                    }));
            sweeper.sweep(); // добираем резерв, если таймер не успел

            assertOnlyFailures(results, ErrorCode.RESERVATION_EXPIRED);
            assertThat(results.get(1).ok()).isTrue();
            // Победил ровно один: либо подтвердили, либо истёк. Третьего состояния нет
            assertThat(status(id)).isEqualTo(results.get(0).ok() ? "CONFIRMED" : "EXPIRED");
        }

        assertThat(reserved(A)).isZero();
        assertThat(total(A) + confirmedQuantity(A)).isEqualTo(1000);
    }

    private UUID reserveOne() {
        return reservations.reserve(new ReserveCommand(UUID.randomUUID(), List.of(new Line(A, 5))))
                .reservation().getId();
    }
}