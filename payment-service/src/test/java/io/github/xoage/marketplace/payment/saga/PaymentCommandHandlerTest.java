package io.github.xoage.marketplace.payment.saga;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.payment.messaging.MessageType;
import io.github.xoage.marketplace.payment.messaging.Messages;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class PaymentCommandHandlerTest extends AbstractSagaTest {

    private static final UUID MERCHANT = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    @Autowired PaymentCommandHandler handler;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM outbox");
        jdbc.update("DELETE FROM order_payments");
        jdbc.update("""
                INSERT INTO accounts (id, owner_id, type, currency, balance, version, created_at)
                VALUES (?, 'merchant', 'WALLET', 'RUB', 0, 0, now())
                ON CONFLICT (id) DO UPDATE SET balance = 0
                """, MERCHANT);
    }

    private UUID newAccount(String balance) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO accounts (id, owner_id, type, currency, balance, version, created_at)
                VALUES (?, ?, 'WALLET', 'RUB', ?, 0, now())
                """, id, "customer-" + id, new BigDecimal(balance));
        return id;
    }

    private BigDecimal balance(UUID accountId) {
        return jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, accountId);
    }

    private List<String> replyTypes(UUID orderId) {
        return jdbc.queryForList(
                "SELECT type FROM outbox WHERE aggregate_id = ? ORDER BY created_at, id", String.class, orderId);
    }

    private String lastPayload(UUID orderId) {
        return jdbc.queryForObject(
                "SELECT payload FROM outbox WHERE aggregate_id = ? ORDER BY created_at DESC, id DESC LIMIT 1",
                String.class, orderId);
    }

    private Messages.ChargePayment charge(UUID orderId, UUID account, String amount) {
        return new Messages.ChargePayment(orderId, account, new BigDecimal(amount), "RUB");
    }

    @Test
    @DisplayName("Списание: деньги у продавца, ответ PAYMENT_CHARGED")
    void chargeMovesMoney() {
        UUID customer = newAccount("100.00");
        UUID order = UUID.randomUUID();

        handler.charge(charge(order, customer, "40.00"));

        assertThat(replyTypes(order)).containsExactly(MessageType.PAYMENT_CHARGED);
        assertThat(balance(customer)).isEqualByComparingTo("60.00");
        assertThat(balance(MERCHANT)).isEqualByComparingTo("40.00");
    }

    @Test
    @DisplayName("Нехватка денег: PAYMENT_FAILED, баланс не тронут, платёж FAILED")
    void insufficientFundsFails() {
        UUID customer = newAccount("10.00");
        UUID order = UUID.randomUUID();

        handler.charge(charge(order, customer, "40.00"));

        assertThat(replyTypes(order)).containsExactly(MessageType.PAYMENT_FAILED);
        assertThat(lastPayload(order)).contains("INSUFFICIENT_FUNDS");
        assertThat(balance(customer)).isEqualByComparingTo("10.00");
        assertThat(jdbc.queryForObject("SELECT status FROM order_payments WHERE order_id = ?",
                String.class, order)).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("Повторное списание: один перевод, дубль ответа")
    void duplicateChargeMovesMoneyOnce() {
        UUID customer = newAccount("100.00");
        UUID order = UUID.randomUUID();

        handler.charge(charge(order, customer, "40.00"));
        handler.charge(charge(order, customer, "40.00"));

        assertThat(replyTypes(order)).containsExactly(MessageType.PAYMENT_CHARGED, MessageType.PAYMENT_CHARGED);
        assertThat(balance(customer)).isEqualByComparingTo("60.00");
    }

    @Test
    @DisplayName("Повтор после отказа даёт тот же отказ")
    void failedChargeIsReplayedAsFailed() {
        UUID customer = newAccount("10.00");
        UUID order = UUID.randomUUID();

        handler.charge(charge(order, customer, "40.00"));
        handler.charge(charge(order, customer, "40.00"));

        assertThat(replyTypes(order)).containsExactly(MessageType.PAYMENT_FAILED, MessageType.PAYMENT_FAILED);
        assertThat(lastPayload(order)).contains("INSUFFICIENT_FUNDS");
    }

    @Test
    @DisplayName("Возврат возвращает деньги и идемпотентен")
    void refundReturnsMoneyOnce() {
        UUID customer = newAccount("100.00");
        UUID order = UUID.randomUUID();
        handler.charge(charge(order, customer, "40.00"));

        handler.refund(new Messages.RefundPayment(order));
        handler.refund(new Messages.RefundPayment(order));

        assertThat(replyTypes(order)).containsExactly(MessageType.PAYMENT_CHARGED,
                MessageType.PAYMENT_REFUNDED, MessageType.PAYMENT_REFUNDED);
        assertThat(balance(customer)).isEqualByComparingTo("100.00");
        assertThat(balance(MERCHANT)).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Возврат без списания: ответ есть, денег не двигаем")
    void refundWithoutChargeIsNoop() {
        UUID order = UUID.randomUUID();

        handler.refund(new Messages.RefundPayment(order));

        assertThat(replyTypes(order)).containsExactly(MessageType.PAYMENT_REFUNDED);
    }
}
