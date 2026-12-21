package io.github.xoage.marketplace.order.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.order.AbstractIntegrationTest;
import io.github.xoage.marketplace.order.messaging.Topics;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.kafka.KafkaContainer;

class OutboxRelayTest extends AbstractIntegrationTest {

    @Autowired OutboxRelay relay;
    @Autowired JdbcTemplate jdbc;
    @Autowired KafkaContainer kafka;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM outbox");
    }

    private void enqueue(UUID orderId, String type, int seq) {
        jdbc.update("""
                INSERT INTO outbox (id, aggregate_id, topic, message_key, type, payload, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now() + (? * interval '1 millisecond'))
                """, UUID.randomUUID(), orderId, Topics.INVENTORY_COMMANDS,
                orderId.toString(), type, "{\"seq\":" + seq + "}", seq);
    }

    private List<ConsumerRecord<String, String>> consume(UUID orderId, int expected) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> result = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(Topics.INVENTORY_COMMANDS));
            long deadline = System.currentTimeMillis() + 15_000;
            while (result.size() < expected && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (orderId.toString().equals(r.key())) {
                        result.add(r);
                    }
                }
            }
        }
        return result;
    }

    @Test
    @DisplayName("Сообщение уходит в Kafka с ключом orderId и помечается отправленным")
    void publishesAndMarks() {
        UUID orderId = UUID.randomUUID();
        enqueue(orderId, "RESERVE_STOCK", 1);

        assertThat(relay.publishBatch()).isEqualTo(1);

        var records = consume(orderId, 1);
        assertThat(records).hasSize(1);
        assertThat(records.get(0).value()).isEqualTo("{\"seq\":1}");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE published_at IS NULL", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Пустой outbox: ничего не отправляется")
    void emptyOutbox() {
        assertThat(relay.publishBatch()).isZero();
    }

    @Test
    @DisplayName("Отправленные строки не отправляются повторно")
    void doesNotResend() {
        UUID orderId = UUID.randomUUID();
        enqueue(orderId, "RESERVE_STOCK", 1);

        assertThat(relay.publishBatch()).isEqualTo(1);
        assertThat(relay.publishBatch()).isZero();
        assertThat(consume(orderId, 2)).hasSize(1);
    }

    @Test
    @DisplayName("Пачки по 2, порядок сообщений одного заказа сохраняется")
    void batchesKeepOrder() {
        UUID orderId = UUID.randomUUID();
        for (int i = 1; i <= 5; i++) {
            enqueue(orderId, "RESERVE_STOCK", i);
        }

        assertThat(relay.publishBatch()).isEqualTo(2);
        assertThat(relay.publishBatch()).isEqualTo(2);
        assertThat(relay.publishBatch()).isEqualTo(1);
        assertThat(relay.publishBatch()).isZero();

        assertThat(consume(orderId, 5)).extracting(ConsumerRecord::value)
                .containsExactly("{\"seq\":1}", "{\"seq\":2}", "{\"seq\":3}",
                        "{\"seq\":4}", "{\"seq\":5}");
    }
}
