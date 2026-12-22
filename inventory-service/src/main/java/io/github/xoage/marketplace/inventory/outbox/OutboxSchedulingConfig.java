package io.github.xoage.marketplace.inventory.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "inventory.outbox.enabled", havingValue = "true")
public class OutboxSchedulingConfig {
}
