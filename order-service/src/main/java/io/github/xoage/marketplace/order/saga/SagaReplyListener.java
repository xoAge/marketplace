package io.github.xoage.marketplace.order.saga;

import io.github.xoage.marketplace.order.messaging.MessageCodec;
import io.github.xoage.marketplace.order.messaging.MessageEnvelope;
import io.github.xoage.marketplace.order.messaging.Topics;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class SagaReplyListener {

    private final MessageCodec codec;
    private final SagaService saga;

    public SagaReplyListener(MessageCodec codec, SagaService saga) {
        this.codec = codec;
        this.saga = saga;
    }

    @KafkaListener(topics = {Topics.INVENTORY_EVENTS, Topics.PAYMENT_EVENTS})
    public void onMessage(String json) {
        MessageEnvelope envelope = codec.decode(json);
        saga.handle(envelope.orderId(), envelope.type());
    }
}
