package io.github.xoage.marketplace.inventory.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.xoage.marketplace.inventory.AbstractIntegrationTest;
import io.github.xoage.marketplace.inventory.messaging.MessageCodec;
import io.github.xoage.marketplace.inventory.messaging.MessageEnvelope;
import io.github.xoage.marketplace.inventory.messaging.MessageType;
import io.github.xoage.marketplace.inventory.messaging.Messages;
import io.github.xoage.marketplace.inventory.messaging.Topics;
import io.github.xoage.marketplace.inventory.outbox.OutboxRelay;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;

class SagaCommandListenerTest extends AbstractIntegrationTest {

    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired MessageCodec codec;
    @Autowired OutboxRelay relay;
    @Autowired JdbcTemplate jdbc;
    @Autowired KafkaContainer kafka;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM outbox");
        jdbc.update("DELETE FROM reservation_items");
        jdbc.update("DELETE FROM reservations");
        jdbc.update("DELETE FROM stock");
    }

    @Test
    @DisplayName("Команда RESERVE_STOCK из Kafka приводит к ответу STOCK_RESERVED в топике событий")
    void commandToReplyThroughKafka() throws Exception {
        UUID product = UUID.randomUUID();
        jdbc.update("INSERT INTO stock (product_id, total, reserved, updated_at) VALUES (?, 10, 0, now())",
                product);
        UUID order = UUID.randomUUID();
        var cmd = new Messages.ReserveStock(order, List.of(new Messages.Item(product, 3)));

        kafkaTemplate.send(Topics.INVENTORY_COMMANDS, order.toString(),
                codec.encode(MessageType.RESERVE_STOCK, order, cmd)).get(10, TimeUnit.SECONDS);

        await().atMost(Duration.ofSeconds(30)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ?", Integer.class, order) == 1);
        while (relay.publishBatch() > 0) {
            // публикуем всё накопленное
        }

        List<MessageEnvelope> replies = consumeEvents(order);
        assertThat(replies).hasSize(1);
        assertThat(replies.get(0).type()).isEqualTo(MessageType.STOCK_RESERVED);
        assertThat(replies.get(0).orderId()).isEqualTo(order);
    }

    private List<MessageEnvelope> consumeEvents(UUID order) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<MessageEnvelope> result = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(Topics.INVENTORY_EVENTS));
            long deadline = System.currentTimeMillis() + 15_000;
            while (result.isEmpty() && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (order.toString().equals(r.key())) {
                        result.add(codec.decode(r.value()));
                    }
                }
            }
        }
        return result;
    }
}
