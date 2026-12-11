package io.github.xoage.marketplace.inventory;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfig.class)
abstract class AbstractIntegrationTest {
}