package io.github.xoage.marketplace.order.saga;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.order.AbstractIntegrationTest;
import io.github.xoage.marketplace.order.messaging.MessageType;
import io.github.xoage.marketplace.order.order.CreateOrderRequest;
import io.github.xoage.marketplace.order.order.OrderService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class SagaServiceTest extends AbstractIntegrationTest {

    @Autowired SagaService saga;
    @Autowired OrderService orders;
    @Autowired JdbcTemplate jdbc;

    private UUID newOrder() {
        return orders.create(new CreateOrderRequest(UUID.randomUUID(), "RUB",
                List.of(new CreateOrderRequest.Item(UUID.randomUUID(), 2, new BigDecimal("10.00")))));
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id);
    }

    private List<String> commands(UUID id) {
        return jdbc.queryForList(
                "SELECT type FROM outbox WHERE aggregate_id = ? ORDER BY created_at, id", String.class, id);
    }

    @Test
    @DisplayName("Успешный путь: NEW -> STOCK_RESERVED -> PAID -> CONFIRMED")
    void happyPath() {
        UUID id = newOrder();

        saga.handle(id, MessageType.STOCK_RESERVED);
        assertThat(status(id)).isEqualTo("STOCK_RESERVED");
        saga.handle(id, MessageType.PAYMENT_CHARGED);
        assertThat(status(id)).isEqualTo("PAID");
        saga.handle(id, MessageType.STOCK_CONFIRMED);
        assertThat(status(id)).isEqualTo("CONFIRMED");

        assertThat(commands(id)).containsExactly(MessageType.RESERVE_STOCK,
                MessageType.CHARGE_PAYMENT, MessageType.CONFIRM_STOCK);
    }

    @Test
    @DisplayName("Отказ оплаты: освобождаем резерв и отменяем заказ")
    void paymentFailureReleasesStock() {
        UUID id = newOrder();
        saga.handle(id, MessageType.STOCK_RESERVED);

        saga.handle(id, MessageType.PAYMENT_FAILED);
        assertThat(status(id)).isEqualTo("CANCELLING");
        saga.handle(id, MessageType.STOCK_RELEASED);
        assertThat(status(id)).isEqualTo("CANCELLED");

        assertThat(commands(id)).containsExactly(MessageType.RESERVE_STOCK,
                MessageType.CHARGE_PAYMENT, MessageType.RELEASE_STOCK);
    }

    @Test
    @DisplayName("Подтверждение не удалось после оплаты: возврат денег и отмена")
    void confirmFailureRefundsPayment() {
        UUID id = newOrder();
        saga.handle(id, MessageType.STOCK_RESERVED);
        saga.handle(id, MessageType.PAYMENT_CHARGED);

        saga.handle(id, MessageType.STOCK_CONFIRM_FAILED);
        assertThat(status(id)).isEqualTo("CANCELLING");
        saga.handle(id, MessageType.PAYMENT_REFUNDED);
        assertThat(status(id)).isEqualTo("CANCELLED");

        assertThat(commands(id)).last().isEqualTo(MessageType.REFUND_PAYMENT);
    }

    @Test
    @DisplayName("Отказ резерва: REJECTED без дальнейших команд")
    void stockRejectionEndsOrder() {
        UUID id = newOrder();

        saga.handle(id, MessageType.STOCK_REJECTED);

        assertThat(status(id)).isEqualTo("REJECTED");
        assertThat(commands(id)).containsExactly(MessageType.RESERVE_STOCK);
    }

    @Test
    @DisplayName("Повторный ответ не даёт второй команды")
    void duplicateReplyIsIgnored() {
        UUID id = newOrder();

        saga.handle(id, MessageType.STOCK_RESERVED);
        saga.handle(id, MessageType.STOCK_RESERVED);

        assertThat(commands(id)).containsExactly(MessageType.RESERVE_STOCK, MessageType.CHARGE_PAYMENT);
    }

    @Test
    @DisplayName("Поздняя оплата отменённого заказа: возврат без смены состояния")
    void latePaymentIsRefunded() {
        UUID id = newOrder();
        saga.handle(id, MessageType.STOCK_RESERVED);
        saga.handle(id, MessageType.STOCK_EXPIRED);
        assertThat(status(id)).isEqualTo("CANCELLED");

        saga.handle(id, MessageType.PAYMENT_CHARGED);

        assertThat(status(id)).isEqualTo("CANCELLED");
        assertThat(commands(id)).last().isEqualTo(MessageType.REFUND_PAYMENT);
    }

    @Test
    @DisplayName("Ответ для неизвестного заказа пропускается без ошибки")
    void unknownOrderIsSkipped() {
        UUID id = UUID.randomUUID();

        saga.handle(id, MessageType.STOCK_RESERVED);

        assertThat(commands(id)).isEmpty();
    }

    @Test
    @DisplayName("10 одновременных одинаковых ответов дают ровно одну команду CHARGE_PAYMENT")
    void concurrentDuplicatesProduceSingleCommand() throws Exception {
        UUID id = newOrder();
        ExecutorService pool = Executors.newFixedThreadPool(10);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                saga.handle(id, MessageType.STOCK_RESERVED);
                return null;
            }));
        }
        start.countDown();
        for (Future<Object> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND type = 'CHARGE_PAYMENT'",
                Integer.class, id)).isEqualTo(1);
        assertThat(status(id)).isEqualTo("STOCK_RESERVED");
    }
}
