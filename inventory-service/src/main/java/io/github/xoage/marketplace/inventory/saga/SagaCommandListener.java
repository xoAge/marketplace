package io.github.xoage.marketplace.inventory.saga;

import io.github.xoage.marketplace.inventory.messaging.MessageCodec;
import io.github.xoage.marketplace.inventory.messaging.MessageEnvelope;
import io.github.xoage.marketplace.inventory.messaging.MessageType;
import io.github.xoage.marketplace.inventory.messaging.Messages;
import io.github.xoage.marketplace.inventory.messaging.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class SagaCommandListener {

    private static final Logger log = LoggerFactory.getLogger(SagaCommandListener.class);

    private final MessageCodec codec;
    private final SagaCommandHandler handler;

    public SagaCommandListener(MessageCodec codec, SagaCommandHandler handler) {
        this.codec = codec;
        this.handler = handler;
    }

    @KafkaListener(topics = Topics.INVENTORY_COMMANDS)
    public void onMessage(String json) {
        MessageEnvelope envelope = codec.decode(json);
        switch (envelope.type()) {
            case MessageType.RESERVE_STOCK ->
                    handler.reserve(codec.payload(envelope, Messages.ReserveStock.class));
            case MessageType.CONFIRM_STOCK ->
                    handler.confirm(codec.payload(envelope, Messages.ConfirmStock.class));
            case MessageType.RELEASE_STOCK ->
                    handler.release(codec.payload(envelope, Messages.ReleaseStock.class));
            default -> log.warn("Неизвестная команда {}, пропуск", envelope.type());
        }
    }
}
