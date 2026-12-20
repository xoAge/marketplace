package io.github.xoage.marketplace.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import io.github.xoage.marketplace.order.AbstractIntegrationTest;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderRepositoryTest extends AbstractIntegrationTest {

    @Autowired
    OrderRepository orders;

    @Test
    @Transactional
    @DisplayName("Повторный переход не меняет заказ")
    void repeatedTransitionDoesNotChangeOrder() {
        UUID id = UUID.randomUUID();
        orders.insertNew(id, UUID.randomUUID(), new BigDecimal("10.00"), "RUB", Instant.now());

        int first = orders.transition(id, "NEW", "STOCK_RESERVED", Instant.now());
        int second = orders.transition(id, "NEW", "STOCK_RESERVED", Instant.now());

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        assertThat(orders.findById(id).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.STOCK_RESERVED);
    }
}
