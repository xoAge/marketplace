package io.github.xoage.marketplace.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class MigrationSchemaTest extends AbstractIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private UUID insertOrder(String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, customer_id, status, total_amount, currency, created_at, updated_at)
                VALUES (?, ?, ?, 10.00, 'RUB', now(), now())
                """, id, UUID.randomUUID(), status);
        return id;
    }

    @Test
    void statusCheckRejectsUnknownValue() {
        assertThatThrownBy(() -> insertOrder("UNKNOWN"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void totalCheckRejectsNegativeAmount() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO orders (id, customer_id, status, total_amount, currency, created_at, updated_at)
                VALUES (?, ?, 'NEW', -1, 'RUB', now(), now())
                """, UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void quantityMustBePositive() {
        UUID orderId = insertOrder("NEW");
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO order_items VALUES (?, ?, 0, 1.00)", orderId, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateProductViolatesPk() {
        UUID orderId = insertOrder("NEW");
        UUID productId = UUID.randomUUID();
        jdbc.update("INSERT INTO order_items VALUES (?, ?, 1, 1.00)", orderId, productId);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO order_items VALUES (?, ?, 2, 1.00)", orderId, productId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void itemWithoutOrderViolatesFk() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO order_items VALUES (?, ?, 1, 1.00)", UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void outboxIndexIsPartial() {
        List<String> defs = jdbc.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_outbox_unpublished'",
                String.class);
        assertThat(defs).hasSize(1);
        assertThat(defs.get(0)).contains("WHERE (published_at IS NULL)");
    }
}

