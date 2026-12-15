package io.github.xoage.marketplace.inventory.reservation;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("inventory.reservation")
public record ReservationProperties(
        @DefaultValue("15m") Duration ttl,
        @DefaultValue Sweep sweep) {

    /** Параметры планировщика снятия просроченных резервов. */
    public record Sweep(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("PT30S") Duration interval,
            @DefaultValue("100") int batchSize) {
    }
}