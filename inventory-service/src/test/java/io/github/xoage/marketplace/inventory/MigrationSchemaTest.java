package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers
class MigrationSchemaTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    JdbcClient jdbc;

    @Test
    void reservedCannotExceedTotal() {
        assertThatThrownBy(() -> jdbc.sql(
                        "INSERT INTO stock(product_id, total, reserved) VALUES (gen_random_uuid(), 5, 6)")
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void negativeReservedIsRejected() {
        assertThatThrownBy(() -> jdbc.sql(
                        "INSERT INTO stock(product_id, total, reserved) VALUES (gen_random_uuid(), 5, -1)")
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void secondReservationForSameOrderIsRejected() {
        var orderId = UUID.randomUUID();
        String sql = "INSERT INTO reservations(id, order_id, status, expires_at) "
                + "VALUES (:id, :o, 'RESERVED', now())";
        jdbc.sql(sql).param("id", UUID.randomUUID()).param("o", orderId).update();
        assertThatThrownBy(() ->
                jdbc.sql(sql).param("id", UUID.randomUUID()).param("o", orderId).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}