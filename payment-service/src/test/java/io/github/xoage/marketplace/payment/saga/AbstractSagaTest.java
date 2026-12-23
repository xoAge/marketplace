package io.github.xoage.marketplace.payment.saga;

import io.github.xoage.marketplace.payment.TestcontainersConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "payment.outbox.enabled=false",
        "payment.outbox.batch-size=2",
        "payment.saga.merchant-account-id=00000000-0000-0000-0000-0000000000a1"
})
@Import(TestcontainersConfiguration.class)
public abstract class AbstractSagaTest {
}
