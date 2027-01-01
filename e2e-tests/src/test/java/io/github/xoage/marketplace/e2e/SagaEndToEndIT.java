package io.github.xoage.marketplace.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SagaEndToEndIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final Set<String> TERMINAL = Set.of("CONFIRMED", "CANCELLED", "REJECTED");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"([A-Z_]+)\"");
    private static final String USER_SUB = "11111111-1111-1111-1111-111111111111";

    private static E2eEnvironment env;

    @BeforeAll
    static void up() {
        env = E2eEnvironment.get();
    }

    // ---------- сценарии ----------

    @Test
    @DisplayName("Успех: заказ CONFIRMED, товар списан, деньги списаны")
    void happyPath() throws Exception {
        UUID customer = newCustomer("100.00");
        UUID product = newProduct(10);

        UUID order = placeOrder(customer, product, 2, "10.00");

        assertThat(awaitTerminal(order)).isEqualTo("CONFIRMED");
        assertThat(balance(customer)).isEqualByComparingTo("80.00");
        assertThat(total(product)).isEqualTo(8);
        assertThat(reserved(product)).isZero();
        assertThat(paymentStatus(order)).isEqualTo("CHARGED");
    }

    @Test
    @DisplayName("Нет товара: заказ REJECTED, деньги не тронуты, резерва нет")
    void insufficientStockRejectsOrder() throws Exception {
        UUID customer = newCustomer("100.00");
        UUID product = newProduct(1);

        UUID order = placeOrder(customer, product, 2, "10.00");

        assertThat(awaitTerminal(order)).isEqualTo("REJECTED");
        assertThat(balance(customer)).isEqualByComparingTo("100.00");
        assertThat(reserved(product)).isZero();
        assertThat(total(product)).isEqualTo(1);
        assertThat(reservationCount(order)).isZero();
        assertThat(paymentStatus(order)).isNull();
    }

    @Test
    @DisplayName("Нет денег: заказ CANCELLED, резерв освобождён, платёж FAILED")
    void insufficientFundsCancelsOrder() throws Exception {
        UUID customer = newCustomer("5.00");
        UUID product = newProduct(10);

        UUID order = placeOrder(customer, product, 2, "10.00");

        assertThat(awaitTerminal(order)).isEqualTo("CANCELLED");
        assertThat(balance(customer)).isEqualByComparingTo("5.00");
        assertThat(reserved(product)).isZero();
        assertThat(total(product)).isEqualTo(10);
        assertThat(paymentStatus(order)).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("Резерв истёк, пока payment недоступен: заказ отменён, поздняя оплата возвращена")
    void expiredReservationCancelsOrderAndLatePaymentIsRefunded() throws Exception {
        UUID customer = newCustomer("100.00");
        UUID product = newProduct(10);
        env.payment.stop();
        try {
            UUID order = placeOrder(customer, product, 2, "10.00");
            awaitStatus(order, "STOCK_RESERVED");

            // Не Instant.now(): часы Docker на WSL2 дрейфуют.
            env.db.update("inventory",
                    "UPDATE reservations SET expires_at = now() - interval '1 hour' WHERE order_id = ?", order);
            awaitStatus(order, "CANCELLED");

            env.payment.start();
            env.payment.awaitStarted(E2eEnvironment.STARTUP);

            Await.until("платёж по заказу возвращён", TIMEOUT, () -> "REFUNDED".equals(paymentStatus(order)));
            assertThat(balance(customer)).isEqualByComparingTo("100.00");
            assertThat(orderStatus(order)).isEqualTo("CANCELLED");
            assertThat(reserved(product)).isZero();
            assertThat(total(product)).isEqualTo(10);
        } finally {
            if (!env.payment.isRunning()) {
                env.payment.start();
                env.payment.awaitStarted(E2eEnvironment.STARTUP);
            }
        }
    }

    @Test
    @DisplayName("Inventory недоступен при создании заказа: сага продолжается после его запуска")
    void sagaSurvivesInventoryOutage() throws Exception {
        UUID customer = newCustomer("100.00");
        UUID product = newProduct(10);
        env.inventory.stop();
        try {
            UUID order = placeOrder(customer, product, 2, "10.00");
            Thread.sleep(3000);
            assertThat(orderStatus(order)).isEqualTo("NEW");

            env.inventory.start();
            env.inventory.awaitStarted(E2eEnvironment.STARTUP);

            assertThat(awaitTerminal(order)).isEqualTo("CONFIRMED");
            assertThat(balance(customer)).isEqualByComparingTo("80.00");
            assertThat(total(product)).isEqualTo(8);
        } finally {
            if (!env.inventory.isRunning()) {
                env.inventory.start();
                env.inventory.awaitStarted(E2eEnvironment.STARTUP);
            }
        }
    }

    @Test
    @DisplayName("5 заказов на 3 штуки: ровно 3 CONFIRMED и 2 REJECTED, списано 3 раза")
    void concurrentOrdersNeverOversell() throws Exception {
        int orders = 5;
        UUID product = newProduct(3);
        List<UUID> customers = IntStream.range(0, orders).mapToObj(i -> newCustomer("100.00")).toList();

        ExecutorService pool = Executors.newFixedThreadPool(orders);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<UUID>> futures = new ArrayList<>();
        for (UUID customer : customers) {
            futures.add(pool.submit(() -> {
                start.await();
                return placeOrder(customer, product, 1, "10.00");
            }));
        }
        start.countDown();
        List<UUID> placed = new ArrayList<>();
        for (Future<UUID> future : futures) {
            placed.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        Map<String, Long> byStatus = placed.stream()
                .collect(Collectors.groupingBy(this::awaitTerminal, Collectors.counting()));

        assertThat(byStatus).containsExactlyInAnyOrderEntriesOf(Map.of("CONFIRMED", 3L, "REJECTED", 2L));
        assertThat(total(product)).isZero();
        assertThat(reserved(product)).isZero();
        long charged = customers.stream()
                .filter(c -> balance(c).compareTo(new BigDecimal("90.00")) == 0).count();
        long untouched = customers.stream()
                .filter(c -> balance(c).compareTo(new BigDecimal("100.00")) == 0).count();
        assertThat(charged).isEqualTo(3);
        assertThat(untouched).isEqualTo(2);
    }

    private static String bearer() {
        return "Bearer " + env.issuer.token(USER_SUB, "orders:read", "orders:write");
    }

    // ---------- заказы ----------

    private UUID placeOrder(UUID customer, UUID product, int quantity, String price) throws Exception {
        String body = """
                {"customerId":"%s","currency":"RUB",
                 "items":[{"productId":"%s","quantity":%d,"unitPrice":%s}]}
                """.formatted(customer, product, quantity, price);
        HttpRequest request = HttpRequest.newBuilder(URI.create(orderUrl("/orders")))
                .header("Authorization", bearer())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = env.http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
        String location = response.headers().firstValue("Location").orElseThrow();
        return UUID.fromString(location.substring(location.lastIndexOf('/') + 1));
    }

    private String orderStatus(UUID id) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(orderUrl("/orders/" + id)))
                    .header("Authorization", bearer())
                    .GET()
                    .build();
            HttpResponse<String> response = env.http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("GET /orders/" + id + " вернул " + response.statusCode());
            }
            Matcher matcher = STATUS.matcher(response.body());
            if (!matcher.find()) {
                throw new IllegalStateException("В ответе нет статуса: " + response.body());
            }
            return matcher.group(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private String orderUrl(String path) {
        return "http://localhost:" + env.order.port() + path;
    }

    private String awaitTerminal(UUID id) {
        String[] last = {"?"};
        try {
            Await.until("заказ " + id + " достиг конечного статуса", TIMEOUT, () -> {
                last[0] = orderStatus(id);
                return TERMINAL.contains(last[0]);
            });
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + ", последний статус: " + last[0], e);
        }
        return last[0];
    }

    private void awaitStatus(UUID id, String wanted) {
        String[] last = {"?"};
        try {
            Await.until("заказ " + id + " в статусе " + wanted, TIMEOUT, () -> {
                last[0] = orderStatus(id);
                return wanted.equals(last[0]);
            });
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + ", последний статус: " + last[0], e);
        }
    }

    // ---------- данные ----------

    private UUID newCustomer(String balance) {
        UUID id = UUID.randomUUID();
        env.db.update("payment", """
                INSERT INTO accounts (id, owner_id, type, currency, balance, version, created_at)
                VALUES (?, ?, 'WALLET', 'RUB', ?, 0, now())
                """, id, "customer-" + id, new BigDecimal(balance));
        return id;
    }

    private UUID newProduct(int total) {
        UUID id = UUID.randomUUID();
        env.db.update("inventory",
                "INSERT INTO stock (product_id, total, reserved, updated_at) VALUES (?, ?, 0, now())", id, total);
        return id;
    }

    private BigDecimal balance(UUID account) {
        return env.db.scalar("payment", BigDecimal.class, "SELECT balance FROM accounts WHERE id = ?", account);
    }

    private Integer total(UUID product) {
        return env.db.scalar("inventory", Integer.class, "SELECT total FROM stock WHERE product_id = ?", product);
    }

    private Integer reserved(UUID product) {
        return env.db.scalar("inventory", Integer.class, "SELECT reserved FROM stock WHERE product_id = ?", product);
    }

    private Long reservationCount(UUID order) {
        return env.db.scalar("inventory", Long.class, "SELECT count(*) FROM reservations WHERE order_id = ?", order);
    }

    private String paymentStatus(UUID order) {
        return env.db.scalar("payment", String.class, "SELECT status FROM order_payments WHERE order_id = ?", order);
    }
}

