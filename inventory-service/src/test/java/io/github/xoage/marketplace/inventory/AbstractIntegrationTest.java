package io.github.xoage.marketplace.inventory;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "inventory.reservation.sweep.enabled=false",
        "inventory.reservation.sweep.batch-size=2",
        "spring.datasource.hikari.maximum-pool-size=50",
        "order.outbox.batch-size=2",
        "inventory.outbox.enabled=false",
        "inventory.outbox.batch-size=2"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
public abstract class AbstractIntegrationTest {
}