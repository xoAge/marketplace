package io.github.xoage.marketplace.inventory.messaging;

import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.util.UUID;

@Component
public class MessageCodec {

    private final JsonMapper mapper;
    private final Clock clock;

    public MessageCodec(JsonMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    public String encode(String type, UUID orderId, Object payload) {
        MessageEnvelope envelope = new MessageEnvelope(
                UUID.randomUUID(), type, orderId, clock.instant(), mapper.valueToTree(payload));
        return mapper.writeValueAsString(envelope);
    }

    public MessageEnvelope decode(String json) {
        return mapper.readValue(json, MessageEnvelope.class);
    }

    public <T> T payload(MessageEnvelope envelope, Class<T> type) {
        return mapper.treeToValue(envelope.payload(), type);
    }
}
