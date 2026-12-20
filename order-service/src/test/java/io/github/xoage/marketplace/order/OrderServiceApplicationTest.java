package io.github.xoage.marketplace.order;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfig.class)
class OrderServiceApplicationTest {

    @Test
    @DisplayName("Контекст приложения загружается")
    void contextLoads() {
    }
}