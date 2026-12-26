package io.github.xoage.marketplace.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.xoage.marketplace.order.AbstractIntegrationTest;
import io.github.xoage.marketplace.order.messaging.MessageType;
import io.github.xoage.marketplace.order.messaging.Topics;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class OrderServiceTest extends AbstractIntegrationTest {

    @Autowired OrderService service;
    @Autowired JdbcTemplate jdbc;

    private CreateOrderRequest.Item item(UUID product, int quantity, String price) {
        return new CreateOrderRequest.Item(product, quantity, new BigDecimal(price));
    }

    private CreateOrderRequest request(UUID customer, CreateOrderRequest.Item... items) {
        return new CreateOrderRequest(customer, "RUB", List.of(items));
    }

    @Test
    @DisplayName("Создание: заказ NEW, позиции и одна команда RESERVE_STOCK в outbox")
    void createWritesOrderItemsAndCommand() {
        UUID product = UUID.randomUUID();

        UUID id = service.create(request(UUID.randomUUID(), item(product, 2, "10.50")));

        OrderResponse order = service.get(id);
        assertThat(order.status()).isEqualTo(OrderStatus.NEW);
        assertThat(order.totalAmount()).isEqualByComparingTo("21.00");
        assertThat(order.items()).hasSize(1);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT topic, message_key, type, payload FROM outbox WHERE aggregate_id = ?", id);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("topic")).isEqualTo(Topics.INVENTORY_COMMANDS);
        assertThat(rows.get(0).get("message_key")).isEqualTo(id.toString());
        assertThat(rows.get(0).get("type")).isEqualTo(MessageType.RESERVE_STOCK);
        assertThat((String) rows.get(0).get("payload")).contains(product.toString());
    }

    @Test
    @DisplayName("Дубли товара склеиваются, сумма считается по склеенным позициям")
    void duplicateProductsAreMerged() {
        UUID product = UUID.randomUUID();

        UUID id = service.create(request(UUID.randomUUID(),
                item(product, 2, "10.00"), item(product, 3, "10.00")));

        OrderResponse order = service.get(id);
        assertThat(order.items()).hasSize(1);
        assertThat(order.items().get(0).quantity()).isEqualTo(5);
        assertThat(order.totalAmount()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Один товар с разными ценами: отказ, ничего не сохранено")
    void conflictingPricesAreRejected() {
        UUID product = UUID.randomUUID();
        UUID customer = UUID.randomUUID();

        assertThatThrownBy(() -> service.create(request(customer,
                item(product, 1, "10.00"), item(product, 1, "11.00"))))
                .isInstanceOf(InvalidOrderException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders WHERE customer_id = ?",
                Integer.class, customer)).isZero();
    }
}
