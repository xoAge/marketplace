package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.inventory.common.ErrorCode;
import io.github.xoage.marketplace.inventory.common.InventoryException;
import io.github.xoage.marketplace.inventory.support.Attempt;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** После каждого теста сверяет кэш остатков с резервами.*/
abstract class AbstractConcurrencyTest extends AbstractIntegrationTest {

    @Autowired
    protected JdbcClient jdbc;

    @BeforeEach
    void truncateAll() {
        jdbc.sql("TRUNCATE reservation_items, reservations, stock").update();
    }

    @AfterEach
    void auditInvariants() {
        // 1. stock.reserved == сумма позиций резервов в статусе RESERVED
        List<String> mismatches = jdbc.sql("""
                SELECT s.product_id AS product_id, s.reserved AS reserved,
                       COALESCE(SUM(ri.quantity) FILTER (WHERE r.status = 'RESERVED'), 0) AS expected
                  FROM stock s
                  LEFT JOIN reservation_items ri ON ri.product_id = s.product_id
                  LEFT JOIN reservations r ON r.id = ri.reservation_id
                 GROUP BY s.product_id, s.reserved
                HAVING s.reserved <> COALESCE(SUM(ri.quantity) FILTER (WHERE r.status = 'RESERVED'), 0)
                """)
                .query((rs, n) -> "товар %s: reserved=%d, по резервам RESERVED=%d"
                        .formatted(rs.getObject("product_id"), rs.getInt("reserved"), rs.getLong("expected")))
                .list();
        assertThat(mismatches).as("stock.reserved расходится с резервами").isEmpty();

        // 2. Ни одного резерва без позиций: частично созданный резерв не должен переживать откат
        assertThat(jdbc.sql("""
                SELECT count(*) FROM reservations r
                 WHERE NOT EXISTS (SELECT 1 FROM reservation_items i WHERE i.reservation_id = r.id)
                """).query(Integer.class).single()).as("резервы без позиций").isZero();

        // 3. Границы
        assertThat(jdbc.sql("SELECT count(*) FROM stock WHERE reserved < 0 OR reserved > total")
                .query(Integer.class).single()).as("reserved вне [0, total]").isZero();
    }

    // ---- общие помощники ----

    protected static long successes(List<? extends Attempt<?>> attempts) {
        return attempts.stream().filter(Attempt::ok).count();
    }

    /** Все неудачи должны быть бизнес-ошибками из списка.*/
    protected static void assertOnlyFailures(List<? extends Attempt<?>> attempts, ErrorCode... allowed) {
        List<ErrorCode> allowedCodes = List.of(allowed);
        for (Attempt<?> attempt : attempts) {
            if (attempt.ok()) {
                continue;
            }
            assertThat(attempt.error()).as(String.valueOf(attempt.error()))
                    .isInstanceOf(InventoryException.class);
            assertThat(allowedCodes).contains(((InventoryException) attempt.error()).code());
        }
    }

    protected int reserved(UUID product) {
        return jdbc.sql("SELECT reserved FROM stock WHERE product_id = :p")
                .param("p", product).query(Integer.class).single();
    }

    protected int total(UUID product) {
        return jdbc.sql("SELECT total FROM stock WHERE product_id = :p")
                .param("p", product).query(Integer.class).single();
    }

    protected String status(UUID reservationId) {
        return jdbc.sql("SELECT status FROM reservations WHERE id = :id")
                .param("id", reservationId).query(String.class).single();
    }

    protected int countByStatus(String status) {
        return jdbc.sql("SELECT count(*) FROM reservations WHERE status = :s")
                .param("s", status).query(Integer.class).single();
    }

    /** Сколько штук товара ушло по подтверждённым резервам.*/
    protected int confirmedQuantity(UUID product) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(ri.quantity), 0)
                  FROM reservation_items ri JOIN reservations r ON r.id = ri.reservation_id
                 WHERE r.status = 'CONFIRMED' AND ri.product_id = :p
                """).param("p", product).query(Integer.class).single();
    }

    protected void age(UUID reservationId) {
        jdbc.sql("UPDATE reservations SET expires_at = now() - interval '1 hour' WHERE id = :id")
                .param("id", reservationId).update();
    }
}
