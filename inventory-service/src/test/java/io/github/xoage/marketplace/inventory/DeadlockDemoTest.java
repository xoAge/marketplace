package io.github.xoage.marketplace.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.xoage.marketplace.inventory.stock.StockService;
import io.github.xoage.marketplace.inventory.support.Attempt;
import io.github.xoage.marketplace.inventory.support.ConcurrentRunner;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Показывает, от чего нас защищает сортировка*/
class DeadlockDemoTest extends AbstractIntegrationTest {

    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    @Autowired PlatformTransactionManager txManager;
    @Autowired StockService stockService;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void init() {
        jdbc.sql("TRUNCATE reservation_items, reservations, stock").update();
        stockService.setTotal(A, 10);
        stockService.setTotal(B, 10);
    }

    @Test
    void oppositeLockOrderEndsInDeadlock() {
        // Барьер гарантирует, что обе транзакции уже держат первую строку, когда тянутся ко второй
        CyclicBarrier barrier = new CyclicBarrier(2);

        List<Attempt<String>> results = ConcurrentRunner.runAll(List.<Callable<String>>of(
                () -> lockTwice(A, B, () -> await(barrier)),
                () -> lockTwice(B, A, () -> await(barrier))));

        assertThat(results.stream().filter(Attempt::ok).toList()).hasSize(1);
        Attempt<String> victim = results.stream().filter(a -> !a.ok()).findFirst().orElseThrow();
        Throwable root = NestedExceptionUtils.getRootCause(victim.error());
        assertThat(root).isInstanceOf(SQLException.class);
        assertThat(((SQLException) root).getSQLState()).as("deadlock_detected").isEqualTo("40P01");
    }

    @Test
    void sameLockOrderNeverDeadlocks() {
        // Тот же сценарий, но порядок один. Вместо барьера пауза, чтобы окно гонки было широким
        List<Attempt<String>> results = ConcurrentRunner.runAll(List.<Callable<String>>of(
                () -> lockTwice(A, B, () -> pause(300)),
                () -> lockTwice(A, B, () -> pause(300))));

        assertThat(results).allMatch(Attempt::ok);
    }

    private String lockTwice(UUID first, UUID second, Runnable between) {
        return new TransactionTemplate(txManager).execute(status -> {
            touch(first);
            between.run();
            touch(second);
            return "committed";
        });
    }

    private void touch(UUID product) {
        jdbc.sql("UPDATE stock SET updated_at = now() WHERE product_id = :p").param("p", product).update();
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}