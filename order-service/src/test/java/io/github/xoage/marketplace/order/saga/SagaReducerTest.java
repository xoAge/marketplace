package io.github.xoage.marketplace.order.saga;

import static io.github.xoage.marketplace.order.order.OrderStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.order.messaging.MessageType;
import io.github.xoage.marketplace.order.order.OrderStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SagaReducerTest {

    private final SagaReducer reducer = new SagaReducer();

    private SagaReducer.Decision decide(OrderStatus status, String type) {
        return reducer.decide(OrderFixtures.order(status), type);
    }

    @Test
    @DisplayName("Резерв получен: NEW -> STOCK_RESERVED и команда списания")
    void stockReservedStartsPayment() {
        var d = decide(NEW, MessageType.STOCK_RESERVED);
        assertThat(d.next()).isEqualTo(STOCK_RESERVED);
        assertThat(d.commands()).extracting(SagaReducer.Command::type)
                .containsExactly(MessageType.CHARGE_PAYMENT);
    }

    @Test
    @DisplayName("Отказ резерва: NEW -> REJECTED без команд")
    void stockRejectedEndsOrder() {
        var d = decide(NEW, MessageType.STOCK_REJECTED);
        assertThat(d.next()).isEqualTo(REJECTED);
        assertThat(d.commands()).isEmpty();
    }

    @Test
    @DisplayName("Оплата прошла: STOCK_RESERVED -> PAID и подтверждение резерва")
    void paymentChargedConfirmsStock() {
        var d = decide(STOCK_RESERVED, MessageType.PAYMENT_CHARGED);
        assertThat(d.next()).isEqualTo(PAID);
        assertThat(d.commands()).extracting(SagaReducer.Command::type)
                .containsExactly(MessageType.CONFIRM_STOCK);
    }

    @Test
    @DisplayName("Оплата не прошла: освобождаем резерв")
    void paymentFailedReleasesStock() {
        var d = decide(STOCK_RESERVED, MessageType.PAYMENT_FAILED);
        assertThat(d.next()).isEqualTo(CANCELLING);
        assertThat(d.commands()).extracting(SagaReducer.Command::type)
                .containsExactly(MessageType.RELEASE_STOCK);
    }

    @Test
    @DisplayName("Подтверждение не удалось после оплаты: возврат денег")
    void confirmFailedRefundsPayment() {
        var d = decide(PAID, MessageType.STOCK_CONFIRM_FAILED);
        assertThat(d.next()).isEqualTo(CANCELLING);
        assertThat(d.commands()).extracting(SagaReducer.Command::type)
                .containsExactly(MessageType.REFUND_PAYMENT);
    }

    @Test
    @DisplayName("Резерв истёк до оплаты: заказ отменён сразу")
    void stockExpiredCancelsOrder() {
        assertThat(decide(STOCK_RESERVED, MessageType.STOCK_EXPIRED).next()).isEqualTo(CANCELLED);
        assertThat(decide(PAID, MessageType.STOCK_EXPIRED).isIgnored()).isTrue();
    }

    @Test
    @DisplayName("Поздняя оплата отменённого заказа: возврат без смены состояния")
    void latePaymentIsRefunded() {
        for (OrderStatus s : new OrderStatus[] {CANCELLING, CANCELLED}) {
            var d = decide(s, MessageType.PAYMENT_CHARGED);
            assertThat(d.next()).isNull();
            assertThat(d.commands()).extracting(SagaReducer.Command::type)
                    .containsExactly(MessageType.REFUND_PAYMENT);
        }
    }

    @Test
    @DisplayName("Дубликаты и неизвестные типы игнорируются")
    void duplicatesAndUnknownAreIgnored() {
        assertThat(decide(STOCK_RESERVED, MessageType.STOCK_RESERVED).isIgnored()).isTrue();
        assertThat(decide(CONFIRMED, MessageType.PAYMENT_CHARGED).isIgnored()).isTrue();
        assertThat(decide(NEW, "SOMETHING_ELSE").isIgnored()).isTrue();
    }

    @Test
    @DisplayName("Каждое решение с переходом допустимо по таблице OrderStatus")
    void decisionsRespectTransitionTable() {
        String[] types = {
                MessageType.STOCK_RESERVED, MessageType.STOCK_REJECTED, MessageType.PAYMENT_CHARGED,
                MessageType.PAYMENT_FAILED, MessageType.STOCK_CONFIRMED, MessageType.STOCK_CONFIRM_FAILED,
                MessageType.STOCK_RELEASED, MessageType.PAYMENT_REFUNDED, MessageType.STOCK_EXPIRED
        };
        for (OrderStatus s : OrderStatus.values()) {
            for (String t : types) {
                var d = decide(s, t);
                if (d.next() != null) {
                    assertThat(s.canTransitionTo(d.next())).as("%s + %s", s, t).isTrue();
                }
            }
        }
    }
}
