package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.common.InventoryException;
import io.github.xoage.marketplace.inventory.reservation.ReservationResult;
import io.github.xoage.marketplace.inventory.reservation.ReservationService;
import io.github.xoage.marketplace.inventory.reservation.ReservationStatus;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand;
import io.github.xoage.marketplace.inventory.reservation.ReserveCommand.Line;
import io.github.xoage.marketplace.inventory.stock.StockService;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class ReservationServiceTest extends AbstractIntegrationTest {

    // Фиксированные id: A гарантированно раньше B в порядке блокировок.
    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    @Autowired ReservationService reservationService;
    @Autowired StockService stockService;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("TRUNCATE reservation_items, reservations, stock").update();
    }

    @Test
    void reserveIncreasesReservedAndCreatesReservation() {
        stockService.setTotal(A, 10);

        ReservationResult r = reservationService.reserve(cmd(UUID.randomUUID(), new Line(A, 3)));

        assertThat(r.created()).isTrue();
        assertThat(r.reservation().getStatus()).isEqualTo(ReservationStatus.RESERVED);
        assertThat(r.reservation().getItems()).hasSize(1);
        assertThat(reserved(A)).isEqualTo(3);
    }

    @Test
    void duplicateLinesAreMerged() {
        stockService.setTotal(A, 10);

        ReservationResult r = reservationService.reserve(cmd(UUID.randomUUID(), new Line(A, 2), new Line(A, 3)));

        assertThat(r.reservation().getItems()).singleElement().satisfies(i -> assertThat(i.quantity()).isEqualTo(5));
        assertThat(reserved(A)).isEqualTo(5);
    }

    @Test
    void insufficientStockRollsBackTheWholeReservation() {
        stockService.setTotal(A, 10);
        stockService.setTotal(B, 1);

        // A обработается первым и получит резерв, B упадёт: A обязан откатиться
        ErrorCode code = codeOf(() -> reservationService.reserve(cmd(UUID.randomUUID(), new Line(A, 5), new Line(B, 2))));

        assertThat(code).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
        assertThat(reserved(A)).isZero();
        assertThat(count("reservations")).isZero();
    }

    @Test
    void sameOrderTwiceReturnsSameReservationWithoutDoubleReserve() {
        stockService.setTotal(A, 10);
        UUID order = UUID.randomUUID();

        ReservationResult first = reservationService.reserve(cmd(order, new Line(A, 3)));
        ReservationResult second = reservationService.reserve(cmd(order, new Line(A, 3)));

        assertThat(second.created()).isFalse();
        assertThat(second.reservation().getId()).isEqualTo(first.reservation().getId());
        assertThat(reserved(A)).isEqualTo(3);
    }

    @Test
    void sameOrderWithDifferentLinesIsRejected() {
        stockService.setTotal(A, 10);
        UUID order = UUID.randomUUID();
        reservationService.reserve(cmd(order, new Line(A, 3)));

        ErrorCode code = codeOf(() -> reservationService.reserve(cmd(order, new Line(A, 4))));

        assertThat(code).isEqualTo(ErrorCode.ORDER_ALREADY_RESERVED);
        assertThat(reserved(A)).isEqualTo(3);
    }

    @Test
    void unknownProductIsReported() {
        ErrorCode code = codeOf(() -> reservationService.reserve(cmd(UUID.randomUUID(), new Line(A, 1))));

        assertThat(code).isEqualTo(ErrorCode.PRODUCT_NOT_FOUND);
        assertThat(count("reservations")).isZero();
    }

    @Test
    void totalCannotBeLoweredBelowReserved() {
        stockService.setTotal(A, 10);
        reservationService.reserve(cmd(UUID.randomUUID(), new Line(A, 6)));

        assertThat(codeOf(() -> stockService.setTotal(A, 4))).isEqualTo(ErrorCode.STOCK_BELOW_RESERVED);
        stockService.setTotal(A, 6); // ровно по границе: можно
    }

    private static ReserveCommand cmd(UUID orderId, Line... lines) {
        return new ReserveCommand(orderId, List.of(lines));
    }

    private static ErrorCode codeOf(ThrowingCallable callable) {
        return catchThrowableOfType(InventoryException.class, callable).code();
    }

    private int reserved(UUID productId) {
        return jdbc.sql("SELECT reserved FROM stock WHERE product_id = :p")
                .param("p", productId).query(Integer.class).single();
    }

    private int count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }
}