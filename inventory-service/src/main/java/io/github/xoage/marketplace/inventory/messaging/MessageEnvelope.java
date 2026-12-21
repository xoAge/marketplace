package io.github.xoage.marketplace.inventory.messaging;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record MessageEnvelope(UUID messageId,
                              String type,
                              UUID orderId,
                              Instant occurredAt,
                              JsonNode payload) {
}
