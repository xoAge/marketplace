package io.github.xoage.marketplace.inventory.saga;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.inventory.AbstractIntegrationTest;
import io.github.xoage.marketplace.inventory.messaging.MessageType;
import io.github.xoage.marketplace.inventory.messaging.Messages;
import io.github.xoage.marketplace.inventory.reservation.ReservationExpirySweeper;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class SagaCommandHandlerTest extends AbstractIntegrationTest {

    @Autowired
    SagaCommandHandler handler;
    @Autowired ReservationExpirySweeper sweeper;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM outbox");
        jdbc.update("DELETE FROM reservation_items");
        jdbc.update("DELETE FROM reservations");
        jdbc.update("DELETE FROM stock");
    }

    private UUID stock(int total) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO stock (product_id, total, reserved, updated_at) VALUES (?, ?, 0, now())",
                id, total);
        return id;
    }

    private Messages.ReserveStock reserveCmd(UUID orderId, UUID productId, int qty) {
        return new Messages.ReserveStock(orderId, List.of(new Messages.Item(productId, qty)));
    }

    private List<String> replyTypes(UUID orderId) {
        return jdbc.queryForList(
                "SELECT type FROM outbox WHERE aggregate_id = ? ORDER BY created_at, id",
                String.class, orderId);
    }

    private String lastPayload(UUID orderId) {
        return jdbc.queryForObject(
                "SELECT payload FROM outbox WHERE aggregate_id = ? ORDER BY created_at DESC, id DESC LIMIT 1",
                String.class, orderId);
    }

    private int reserved(UUID productId) {
        return jdbc.queryForObject("SELECT reserved FROM stock WHERE product_id = ?", Integer.class, productId);
    }

    private int reservationCount(UUID orderId) {
        return jdbc.queryForObject("SELECT count(*) FROM reservations WHERE order_id = ?", Integer.class, orderId);
    }

    private void age(UUID orderId) {
        jdbc.update("UPDATE reservations SET expires_at = now() - interval '1 hour' WHERE order_id = ?", orderId);
    }

    @Test
    @DisplayName("Успешный reserve: остатки и ответ в одной транзакции")
    void reserveWritesReply() {
        UUID product = stock(10);
        UUID order = UUID.randomUUID();

        handler.reserve(reserveCmd(order, product, 3));

        assertThat(replyTypes(order)).containsExactly(MessageType.STOCK_RESERVED);
        assertThat(reserved(product)).isEqualTo(3);
    }

    @Test
    @DisplayName("Нехватка товара: STOCK_REJECTED, остатки и резервы не тронуты")
    void insufficientStockIsRejected() {
        UUID product = stock(2);
        UUID order = UUID.randomUUID();

        handler.reserve(reserveCmd(order, product, 3));

        assertThat(replyTypes(order)).containsExactly(MessageType.STOCK_REJECTED);
        assertThat(lastPayload(order)).contains("INSUFFICIENT_STOCK");
        assertThat(reserved(product)).isZero();
        assertThat(reservationCount(order)).isZero();
    }

    @Test
    @DisplayName("Повторная команда reserve: один резерв, дубль ответа")
    void repeatedReserveKeepsSingleReservation() {
        UUID product = stock(10);
        UUID order = UUID.randomUUID();

        handler.reserve(reserveCmd(order, product, 3));
        handler.reserve(reserveCmd(order, product, 3));

        assertThat(reservationCount(order)).isEqualTo(1);
        assertThat(reserved(product)).isEqualTo(3);
        assertThat(replyTypes(order))
                .containsExactly(MessageType.STOCK_RESERVED, MessageType.STOCK_RESERVED);
    }

    @Test
    @DisplayName("Reserve после release отклоняется, товар не удерживается")
    void reserveAfterReleaseIsRejected() {
        UUID product = stock(10);
        UUID order = UUID.randomUUID();

        handler.reserve(reserveCmd(order, product, 3));
        handler.release(new Messages.ReleaseStock(order));
        handler.reserve(reserveCmd(order, product, 3));

        assertThat(replyTypes(order)).last().isEqualTo(MessageType.STOCK_REJECTED);
        assertThat(lastPayload(order)).contains("RESERVATION_NOT_ACTIVE");
        assertThat(reserved(product)).isZero();
    }

    @Test
    @DisplayName("Confirm просроченного резерва: STOCK_CONFIRM_FAILED, резерв остаётся RESERVED")
    void confirmOfExpiredFails() {
        UUID product = stock(10);
        UUID order = UUID.randomUUID();
        handler.reserve(reserveCmd(order, product, 3));
        age(order);

        handler.confirm(new Messages.ConfirmStock(order));

        assertThat(replyTypes(order)).last().isEqualTo(MessageType.STOCK_CONFIRM_FAILED);
        assertThat(lastPayload(order)).contains("RESERVATION_EXPIRED");
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE order_id = ?",
                String.class, order)).isEqualTo("RESERVED");
    }

    @Test
    @DisplayName("Confirm для неизвестного заказа: STOCK_CONFIRM_FAILED")
    void confirmUnknownOrder() {
        UUID order = UUID.randomUUID();

        handler.confirm(new Messages.ConfirmStock(order));

        assertThat(replyTypes(order)).containsExactly(MessageType.STOCK_CONFIRM_FAILED);
        assertThat(lastPayload(order)).contains("RESERVATION_NOT_FOUND");
    }

    @Test
    @DisplayName("Release идемпотентен")
    void releaseIsIdempotent() {
        UUID product = stock(10);
        UUID order = UUID.randomUUID();

        handler.reserve(reserveCmd(order, product, 3));
        handler.release(new Messages.ReleaseStock(order));
        handler.release(new Messages.ReleaseStock(order));

        assertThat(replyTypes(order)).containsExactly(
                MessageType.STOCK_RESERVED, MessageType.STOCK_RELEASED, MessageType.STOCK_RELEASED);
        assertThat(reserved(product)).isZero();
    }

    @Test
    @DisplayName("Снятие по таймауту пишет ровно одно STOCK_EXPIRED")
    void sweeperWritesExpiredEventOnce() {
        UUID product = stock(10);
        UUID order = UUID.randomUUID();
        handler.reserve(reserveCmd(order, product, 3));
        age(order);

        sweeper.sweep();
        sweeper.sweep();

        assertThat(replyTypes(order)).containsExactly(MessageType.STOCK_RESERVED, MessageType.STOCK_EXPIRED);
        assertThat(reserved(product)).isZero();
    }
}
