package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.common.InventoryException;
import io.github.xoage.marketplace.inventory.reservation.ReservationExpirySweeper;
import io.github.xoage.marketplace.inventory.reservation.ReservationService;
import io.github.xoage.marketplace.inventory.reservation.ReservationStatus;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand.Line;
import io.github.xoage.marketplace.inventory.stock.StockService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class ReservationExpiryTest extends AbstractIntegrationTest {

    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    @Autowired ReservationExpirySweeper sweeper;
    @Autowired ReservationService reservations;
    @Autowired StockService stockService;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void init() {
        jdbc.sql("TRUNCATE reservation_items, reservations, stock").update();
        stockService.setTotal(A, 100);
        stockService.setTotal(B, 100);
    }

    @Test
    void expiredReservationReleasesStockAndBecomesExpired() {
        UUID id = reserve(new Line(A, 4), new Line(B, 2));
        age(id);

        assertThat(sweeper.sweep()).isEqualTo(1);

        assertThat(status(id)).isEqualTo("EXPIRED");
        assertThat(reserved(A)).isZero();
        assertThat(reserved(B)).isZero();
        assertThat(total(A)).isEqualTo(100); // total не трогаем: товар вернулся, а не списан
    }

    @Test
    void freshReservationIsNotTouched() {
        UUID id = reserve(new Line(A, 4));

        assertThat(sweeper.sweep()).isZero();

        assertThat(status(id)).isEqualTo("RESERVED");
        assertThat(reserved(A)).isEqualTo(4);
    }

    @Test
    void confirmedAndReleasedReservationsAreIgnored() {
        UUID confirmed = reserve(new Line(A, 3));
        UUID released = reserve(new Line(A, 2));
        reservations.confirm(confirmed);
        reservations.release(released);
        age(confirmed);
        age(released);

        assertThat(sweeper.sweep()).isZero();

        assertThat(status(confirmed)).isEqualTo("CONFIRMED");
        assertThat(status(released)).isEqualTo("RELEASED");
        assertThat(total(A)).isEqualTo(97);
        assertThat(reserved(A)).isZero();
    }

    @Test
    void secondSweepDoesNothing() {
        UUID id = reserve(new Line(A, 4));
        age(id);

        assertThat(sweeper.sweep()).isEqualTo(1);
        assertThat(sweeper.sweep()).isZero();

        assertThat(reserved(A)).isZero(); // повторного освобождения не было
    }

    @Test
    void allExpiredAreProcessedEvenWhenMoreThanBatch() {
        List<UUID> ids = IntStream.range(0, 5).mapToObj(i -> reserve(new Line(A, 1))).toList();
        ids.forEach(this::age);

        assertThat(sweeper.sweep()).isEqualTo(5);

        assertThat(reserved(A)).isZero();
        assertThat(countByStatus("EXPIRED")).isEqualTo(5);
    }

    @Test
    void failingReservationDoesNotBlockOthers() {
        UUID broken = reserve(new Line(A, 3));
        UUID healthy = reserve(new Line(B, 2));
        age(broken);
        age(healthy);
        // Портим данные в обход приложения
        jdbc.sql("UPDATE stock SET reserved = 0 WHERE product_id = :p").param("p", A).update();

        assertThat(sweeper.sweep()).isEqualTo(1);

        assertThat(status(healthy)).isEqualTo("EXPIRED");
        assertThat(reserved(B)).isZero();
        assertThat(status(broken)).isEqualTo("RESERVED"); // транзакция откатилась целиком, статус не сменился
    }

    @Test
    void confirmAfterSweepIsRejectedAndReleaseIsIdempotent() {
        UUID id = reserve(new Line(A, 4));
        age(id);
        sweeper.sweep();

        assertThat(codeOf(() -> reservations.confirm(id))).isEqualTo(ErrorCode.RESERVATION_EXPIRED);
        assertThat(reservations.release(id).getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(reserved(A)).isZero();
    }

    @Test
    void concurrentSweepersExpireEachReservationExactlyOnce() throws Exception {
        // Каждый резерв берёт оба товара, заодно проверяем единый порядок блокировок
        List<UUID> ids = IntStream.range(0, 20)
                .mapToObj(i -> reserve(new Line(A, 1), new Line(B, 1))).toList();
        ids.forEach(this::age);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return sweeper.sweep();
            }));
        }
        start.countDown();
        int sum = 0;
        for (Future<Integer> f : futures) {
            sum += f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(sum).isEqualTo(20);
        assertThat(countByStatus("EXPIRED")).isEqualTo(20);
        assertThat(reserved(A)).isZero();
        assertThat(reserved(B)).isZero();
    }

    // ---- помощники ----

    private UUID reserve(Line... lines) {
        return reservations.reserve(new ReserveCommand(UUID.randomUUID(), List.of(lines)))
                .reservation().getId();
    }

    /** Состариваем с запасом: часы БД в Docker могут расходиться с часами приложения. */
    private void age(UUID id) {
        jdbc.sql("UPDATE reservations SET expires_at = now() - interval '1 hour' WHERE id = :id")
                .param("id", id).update();
    }

    private static ErrorCode codeOf(ThrowingCallable callable) {
        return catchThrowableOfType(InventoryException.class, callable).code();
    }

    private String status(UUID id) {
        return jdbc.sql("SELECT status FROM reservations WHERE id = :id")
                .param("id", id).query(String.class).single();
    }

    private int countByStatus(String status) {
        return jdbc.sql("SELECT count(*) FROM reservations WHERE status = :s")
                .param("s", status).query(Integer.class).single();
    }

    private int total(UUID product) {
        return jdbc.sql("SELECT total FROM stock WHERE product_id = :p")
                .param("p", product).query(Integer.class).single();
    }

    private int reserved(UUID product) {
        return jdbc.sql("SELECT reserved FROM stock WHERE product_id = :p")
                .param("p", product).query(Integer.class).single();
    }
}
