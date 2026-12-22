package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class OutboxSchemaTest extends AbstractIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("Индекс неотправленных строк outbox частичный")
    void outboxIndexIsPartial() {
        List<String> defs = jdbc.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_outbox_unpublished'",
                String.class);
        assertThat(defs).hasSize(1);
        assertThat(defs.get(0)).contains("WHERE (published_at IS NULL)");
    }
}
