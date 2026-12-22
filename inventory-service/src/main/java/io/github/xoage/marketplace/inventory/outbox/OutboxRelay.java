package io.github.xoage.marketplace.inventory.outbox;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private final int batchSize;
    private final Duration sendTimeout;

    public OutboxRelay(OutboxRepository outbox,
                       KafkaTemplate<String, String> kafka,
                       Clock clock,
                       @Value("${inventory.outbox.batch-size:100}") int batchSize,
                       @Value("${inventory.outbox.send-timeout:PT15S}") Duration sendTimeout) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.clock = clock;
        this.batchSize = batchSize;
        this.sendTimeout = sendTimeout;
    }

    /** Отправляет одну пачку по порядку и останавливается на первой ошибке. Возвращает число отправленных. */
    @Transactional
    public int publishBatch() {
        List<OutboxMessage> batch = outbox.lockBatch(batchSize);
        int published = 0;
        for (OutboxMessage message : batch) {
            try {
                kafka.send(message.getTopic(), message.getMessageKey(), message.getPayload())
                        .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (ExecutionException | TimeoutException e) {
                log.warn("Outbox: не удалось отправить {} в {}, остановка пачки",
                        message.getId(), message.getTopic(), e);
                break;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            outbox.markPublished(message.getId(), clock.instant());
            published++;
        }
        return published;
    }
}

