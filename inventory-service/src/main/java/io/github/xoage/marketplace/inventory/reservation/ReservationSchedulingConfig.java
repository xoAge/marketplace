package io.github.xoage.marketplace.inventory.reservation;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Планировщик включается флагом.*/
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "inventory.reservation.sweep", name = "enabled",
        havingValue = "true", matchIfMissing = true)
class ReservationSchedulingConfig {
}