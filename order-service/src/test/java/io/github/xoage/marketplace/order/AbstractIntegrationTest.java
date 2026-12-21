package io.github.xoage.marketplace.order;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "spring.datasource.hikari.maximum-pool-size=20",
        "order.outbox.enabled=false",
        "order.outbox.batch-size=2"
})
@Import(TestcontainersConfig.class)
public abstract class AbstractIntegrationTest {
}