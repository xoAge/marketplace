package io.github.xoage.marketplace.payment.messaging;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record MessageEnvelope(UUID messageId,
                              String type,
                              UUID orderId,
                              Instant occurredAt,
                              JsonNode payload) {
}
