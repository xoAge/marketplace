package io.github.xoage.marketplace.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class OrderStatusTest {

    private static final Set<String> ALLOWED = Set.of(
            "NEW->STOCK_RESERVED", "NEW->REJECTED",
            "STOCK_RESERVED->PAID", "STOCK_RESERVED->CANCELLING",
            "STOCK_RESERVED->CANCELLED",
            "PAID->CONFIRMED", "PAID->CANCELLING",
            "CANCELLING->CANCELLED");

    @Test
    void onlyListedTransitionsAreAllowed() {
        for (OrderStatus from : OrderStatus.values()) {
            for (OrderStatus to : OrderStatus.values()) {
                boolean expected = ALLOWED.contains(from + "->" + to);
                assertThat(from.canTransitionTo(to))
                        .as("%s -> %s", from, to)
                        .isEqualTo(expected);
            }
        }
    }

    @Test
    void terminalStatuses() {
        assertThat(OrderStatus.CONFIRMED.isTerminal()).isTrue();
        assertThat(OrderStatus.CANCELLED.isTerminal()).isTrue();
        assertThat(OrderStatus.REJECTED.isTerminal()).isTrue();
        assertThat(OrderStatus.NEW.isTerminal()).isFalse();
    }
}
