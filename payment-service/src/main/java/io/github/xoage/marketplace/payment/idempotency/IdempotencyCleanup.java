package io.github.xoage.marketplace.payment.idempotency;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

//отдельный @Configuration с @EnableScheduling и задача в одном классе - т.к. учебный проект
@Configuration
@EnableScheduling
public class IdempotencyCleanup {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCleanup.class);

    private final JdbcClient jdbc;
    private final int ttlHours;

    public IdempotencyCleanup(JdbcClient jdbc,
                              @Value("${payment.idempotency.ttl-hours:24}") int ttlHours) {
        this.jdbc = jdbc;
        this.ttlHours = ttlHours;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    public void deleteExpired() {
        int deleted = jdbc.sql("DELETE FROM idempotency_keys WHERE created_at < now() - make_interval(hours => :h)")
                .param("h", ttlHours)
                .update();
        if (deleted > 0) {
            log.info("Удалено просроченных ключей идемпотентности: {}", deleted);
        }
    }
}