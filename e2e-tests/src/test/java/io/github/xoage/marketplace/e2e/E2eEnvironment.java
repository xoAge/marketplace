package io.github.xoage.marketplace.e2e;

import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Общее окружение на весь прогон: брокер, PostgreSQL с тремя БД и три сервиса.*/
final class E2eEnvironment {

    static final UUID MERCHANT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final Duration STARTUP = Duration.ofSeconds(120);

    private static E2eEnvironment instance;

    final HttpClient http = HttpClient.newHttpClient();
    PostgreSQLContainer postgres;
    KafkaContainer kafka;
    Db db;
    ManagedApp payment;
    ManagedApp inventory;
    ManagedApp order;
    TestIssuer issuer;

    static synchronized E2eEnvironment get() {
        if (instance == null) {
            E2eEnvironment env = new E2eEnvironment();
            Runtime.getRuntime().addShutdownHook(new Thread(env::close));
            try {
                env.start();
            } catch (Exception e) {
                env.close();
                throw new IllegalStateException("Не удалось поднять окружение e2e", e);
            }
            instance = env;
        }
        return instance;
    }

    private void start() throws Exception {
        Path root = Path.of(System.getProperty("e2e.root", "..")).toAbsolutePath().normalize();
        String version = System.getProperty("e2e.version", "0.1.0-SNAPSHOT");
        Path logs = Path.of("target", "e2e-logs").toAbsolutePath();
        if (Files.isDirectory(logs)) {
            try (var files = Files.list(logs)) {
                files.forEach(p -> p.toFile().delete());
            }
        }

        issuer = new TestIssuer();
        postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
        postgres.start();
        db = new Db(postgres.getHost(), postgres.getMappedPort(5432),
                postgres.getUsername(), postgres.getPassword());
        // order это зарезервированное слово SQL, поэтому имена в кавычках.
        for (String name : List.of("payment", "inventory", "order")) {
            db.update(postgres.getDatabaseName(), "CREATE DATABASE \"" + name + "\"");
        }

        kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.0"))
                .withEnv("KAFKA_LISTENERS", "PLAINTEXT://:9092,BROKER://:9093,CONTROLLER://:9094");
        kafka.start();
        String bootstrap = kafka.getBootstrapServers().replace("PLAINTEXT://", "");

        payment = new ManagedApp("payment-service", jar(root, "payment-service", version),
                logs.resolve("payment.log"), port -> args(port, "payment", bootstrap, List.of(
                "--payment.saga.merchant-account-id=" + MERCHANT_ID,
                "--payment.outbox.interval=PT0.2S")));
        inventory = new ManagedApp("inventory-service", jar(root, "inventory-service", version),
                logs.resolve("inventory.log"), port -> args(port, "inventory", bootstrap, List.of(
                "--inventory.outbox.interval=PT0.2S",
                "--inventory.reservation.sweep.interval=PT1S")));
        order = new ManagedApp("order-service", jar(root, "order-service", version),
                logs.resolve("order.log"), port -> args(port, "order", bootstrap, List.of(
                "--order.outbox.interval=PT0.2S")));

        payment.start();
        inventory.start();
        order.start();
        payment.awaitStarted(STARTUP);
        inventory.awaitStarted(STARTUP);
        order.awaitStarted(STARTUP);

        // Счёт продавца создаём после миграций payment.
        db.update("payment", """
                INSERT INTO accounts (id, owner_id, type, currency, balance, version, created_at)
                VALUES (?, 'merchant', 'WALLET', 'RUB', 0, 0, now())
                """, MERCHANT_ID);
    }

    private List<String> args(int port, String database, String bootstrap, List<String> extra) {
        List<String> result = new ArrayList<>(List.of(
                "--server.port=" + port,
                "--spring.datasource.url=" + db.url(database),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword(),
                "--spring.kafka.bootstrap-servers=" + bootstrap,
                "--spring.security.oauth2.resourceserver.jwt.issuer-uri=" + issuer.url()));
        result.addAll(extra);
        return result;
    }

    private static Path jar(Path root, String module, String version) {
        return root.resolve(module).resolve("target").resolve(module + "-" + version + ".jar");
    }

    void close() {
        for (ManagedApp app : new ManagedApp[] {order, inventory, payment}) {
            if (app != null) {
                app.stop();
            }
        }
        if (issuer != null) {
            issuer.close();
        }
        if (kafka != null) {
            kafka.stop();
        }
        if (postgres != null) {
            postgres.stop();
        }
    }
}
