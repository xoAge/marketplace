package io.github.xoage.marketplace.inventory.outbox;

import io.github.xoage.marketplace.inventory.messaging.MessageCodec;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxWriter {

    private final OutboxRepository outbox;
    private final MessageCodec codec;
    private final Clock clock;

    public OutboxWriter(OutboxRepository outbox, MessageCodec codec, Clock clock) {
        this.outbox = outbox;
        this.codec = codec;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void write(String topic, String type, UUID orderId, Object payload) {
        String json = codec.encode(type, orderId, payload);
        outbox.insert(UUID.randomUUID(), orderId, topic, orderId.toString(), type, json, clock.instant());
    }
}