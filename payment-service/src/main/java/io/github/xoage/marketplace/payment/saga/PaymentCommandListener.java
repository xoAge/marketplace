package io.github.xoage.marketplace.payment.saga;

import io.github.xoage.marketplace.payment.messaging.MessageCodec;
import io.github.xoage.marketplace.payment.messaging.MessageEnvelope;
import io.github.xoage.marketplace.payment.messaging.MessageType;
import io.github.xoage.marketplace.payment.messaging.Messages;
import io.github.xoage.marketplace.payment.messaging.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentCommandListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentCommandListener.class);

    private final MessageCodec codec;
    private final PaymentCommandHandler handler;

    public PaymentCommandListener(MessageCodec codec, PaymentCommandHandler handler) {
        this.codec = codec;
        this.handler = handler;
    }

    @KafkaListener(topics = Topics.PAYMENT_COMMANDS)
    public void onMessage(String json) {
        MessageEnvelope envelope = codec.decode(json);
        switch (envelope.type()) {
            case MessageType.CHARGE_PAYMENT ->
                    handler.charge(codec.payload(envelope, Messages.ChargePayment.class));
            case MessageType.REFUND_PAYMENT ->
                    handler.refund(codec.payload(envelope, Messages.RefundPayment.class));
            default -> log.warn("Неизвестная команда {}, пропуск", envelope.type());
        }
    }
}

