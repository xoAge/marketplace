package io.github.xoage.marketplace.inventory.reservation;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("inventory.reservation")
public record ReservationProperties(@DefaultValue("15m") Duration ttl) {
}
