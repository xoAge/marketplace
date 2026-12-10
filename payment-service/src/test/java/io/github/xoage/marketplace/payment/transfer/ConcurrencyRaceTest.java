package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.TestcontainersConfiguration;
import io.github.xoage.marketplace.payment.account.AccountRepository;
import io.github.xoage.marketplace.payment.account.AccountService;
import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.idempotency.IdempotencyService.Result;
import io.github.xoage.marketplace.payment.support.Attempt;
import io.github.xoage.marketplace.payment.support.ConcurrentRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=50")
@Import(TestcontainersConfiguration.class)
@Timeout(value = 120, unit = TimeUnit.SECONDS) // зависший тест не должен вешать сборку
class ConcurrencyRaceTest {

    @Autowired AccountService accounts;
    @Autowired AccountRepository accountRepository;
    @Autowired TransferService transfers;
    @Autowired TransferFacade facade;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager txManager;

    // ---------- 1. Инвариант? деньги не создаются и не пропадают ----------

    @Test
    void hundredRandomTransfersKeepTotalAndNeverGoNegative() throws Exception {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(wallet("1000.00"));
        }

        Random rnd = new Random(42); // набор переводов повторяется от запуска к запуску
        List<Callable<Transfer>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            int from = rnd.nextInt(5);
            int to = (from + 1 + rnd.nextInt(4)) % 5; // всегда не равно from
            BigDecimal amount = BigDecimal.valueOf(1 + rnd.nextInt(50)).setScale(2);
            tasks.add(() -> transfers.transfer(ids.get(from), ids.get(to), amount, null));
        }

        List<Attempt<Transfer>> attempts = ConcurrentRunner.runAll(tasks);

        // единственная допустимая причина отказа, не хватило денег
        assertThat(attempts).filteredOn(a -> !a.ok())
                .allSatisfy(a -> assertThat(a.code())
                        .as("неожиданная ошибка: %s", a.error())
                        .isEqualTo(ErrorCode.INSUFFICIENT_FUNDS));

        BigDecimal total = ids.stream().map(this::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(total).isEqualByComparingTo("5000.00");
        ids.forEach(id -> assertThat(balance(id)).isGreaterThanOrEqualTo(BigDecimal.ZERO));
    }

    // ---------- 2. два списания не должны пройти на одни и те же деньги ----------

    @Test
    void hotAccountAllowsExactlyAsManyTransfersAsMoneyAllows() throws Exception {
        UUID source = wallet("100.00");
        UUID target = wallet("0.00");

        List<Callable<Transfer>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            tasks.add(() -> transfers.transfer(source, target, new BigDecimal("5.00"), null));
        }

        List<Attempt<Transfer>> attempts = ConcurrentRunner.runAll(tasks);

        assertThat(attempts).filteredOn(Attempt::ok).hasSize(20);       // 100 / 5
        assertThat(attempts).filteredOn(a -> !a.ok())
                .hasSize(80)
                .allSatisfy(a -> assertThat(a.code())
                        .as("неожиданная ошибка: %s", a.error())
                        .isEqualTo(ErrorCode.INSUFFICIENT_FUNDS));
        assertThat(balance(source)).isEqualByComparingTo("0.00");
        assertThat(balance(target)).isEqualByComparingTo("100.00");
    }

    // ---------- 3. встречные переводы, дедлока быть не должно ----------

    @Test
    void oppositeTransfersDoNotDeadlock() throws Exception {
        UUID a = wallet("10000.00");
        UUID b = wallet("10000.00");

        List<Callable<Transfer>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            boolean forward = i % 2 == 0; // 50 переводов A в B и 50 переводов B в A
            UUID from = forward ? a : b;
            UUID to = forward ? b : a;
            tasks.add(() -> transfers.transfer(from, to, new BigDecimal("10.00"), null));
        }

        List<Attempt<Transfer>> attempts = ConcurrentRunner.runAll(tasks);

        assertThat(attempts).filteredOn(at -> !at.ok())
                .as("ни одна попытка не должна упасть, в том числе из-за дедлока")
                .isEmpty();
        // 50 туда и 50 обратно по одинаковой сумме: балансы вернулись к исходным
        assertThat(balance(a)).isEqualByComparingTo("10000.00");
        assertThat(balance(b)).isEqualByComparingTo("10000.00");
    }

    // ---------- 4. в разном порядке блокировок дедлок неизбежен ----------

    @Test
    void lockingInOppositeOrderCausesDeadlock() throws Exception {
        UUID a = wallet("10.00");
        UUID b = wallet("10.00");
        TransactionTemplate tx = new TransactionTemplate(txManager);
        CyclicBarrier bothHoldFirstLock = new CyclicBarrier(2);

        // Каждая транзакция берёт свой первый счёт, ждёт соседа и тянется за вторым
        Callable<Void> aThenB = () -> lockTwo(tx, bothHoldFirstLock, a, b);
        Callable<Void> bThenA = () -> lockTwo(tx, bothHoldFirstLock, b, a);

        List<Attempt<Void>> attempts = ConcurrentRunner.runAll(List.of(aThenB, bThenA));

        assertThat(attempts).filteredOn(Attempt::ok).hasSize(1);
        assertThat(attempts).filteredOn(at -> !at.ok()).hasSize(1)
                .allSatisfy(at -> assertThat(at.error()).hasStackTraceContaining("deadlock detected"));
    }

    private Void lockTwo(TransactionTemplate tx, CyclicBarrier barrier, UUID first, UUID second) {
        return tx.execute(status -> {
            accountRepository.findByIdForUpdate(first);
            try {
                barrier.await(10, TimeUnit.SECONDS); // убеждаемся, что обе транзакции уже держат по счёту
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            accountRepository.findByIdForUpdate(second);
            return null;
        });
    }

    // ---------- 5. Одинаковые запросы одновременно выполнится ровно один ----------

    @Test
    void parallelDuplicatesWithSameKeyApplyOnce() throws Exception {
        UUID account = wallet("0.00");
        String key = UUID.randomUUID().toString();

        List<Callable<Result>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> facade.topup(key, account, new BigDecimal("100.00")));
        }

        List<Attempt<Result>> attempts = ConcurrentRunner.runAll(tasks);

        assertThat(attempts).allSatisfy(at -> assertThat(at.ok())
                .as("ошибка: %s", at.error()).isTrue());
        List<Result> results = attempts.stream().map(Attempt::value).toList();

        assertThat(results).filteredOn(r -> !r.replayed()).hasSize(1);  // один настоящий
        assertThat(results).filteredOn(Result::replayed).hasSize(9);    // девять повторов
        assertThat(results).extracting(Result::body).containsOnly(results.get(0).body()); // тела идентичны
        assertThat(balance(account)).isEqualByComparingTo("100.00");
        assertThat(entriesCount(account)).isEqualTo(1);
    }

    // ---------- 6. Один ключ, но разные тела, одновременно ----------

    @Test
    void parallelRequestsWithSameKeyButDifferentBodies() throws Exception {
        UUID account = wallet("0.00");
        String key = UUID.randomUUID().toString();

        List<Callable<Result>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            BigDecimal amount = new BigDecimal(i % 2 == 0 ? "100.00" : "200.00");
            tasks.add(() -> facade.topup(key, account, amount));
        }

        List<Attempt<Result>> attempts = ConcurrentRunner.runAll(tasks);

        // кто успел первым, того тело победило; остальные с другим телом получают 422
        assertThat(attempts).filteredOn(a -> !a.ok())
                .allSatisfy(a -> assertThat(a.code())
                        .as("неожиданная ошибка: %s", a.error())
                        .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED));
        assertThat(attempts).filteredOn(Attempt::ok)
                .extracting(a -> a.value().body()).hasSize(5).containsOnly(
                        attempts.stream().filter(Attempt::ok).findFirst().orElseThrow().value().body());
        assertThat(attempts).filteredOn(a -> !a.ok()).hasSize(5);
        assertThat(entriesCount(account)).isEqualTo(1);
    }

    // ---------- Глобальная сверка после каждого теста ----------

    @AfterEach
    void ledgerIsConsistent() {
        Long mismatched = jdbc.sql("""
                SELECT count(*) FROM accounts a
                 WHERE a.balance <> COALESCE((
                         SELECT SUM(CASE e.direction WHEN 'CREDIT' THEN e.amount ELSE -e.amount END)
                           FROM ledger_entries e WHERE e.account_id = a.id), 0)
                """).query(Long.class).single();
        BigDecimal total = jdbc.sql("SELECT COALESCE(SUM(balance), 0) FROM accounts")
                .query(BigDecimal.class).single();

        assertThat(mismatched).as("счета, где баланс не равен сумме проводок").isZero();
        assertThat(total).as("сумма всех балансов, включая системный").isEqualByComparingTo("0");
    }

    // ---------- вспомогательные методы ----------

    private UUID wallet(String initialBalance) {
        UUID id = accounts.createWallet("race-" + UUID.randomUUID(), "RUB").getId();
        BigDecimal initial = new BigDecimal(initialBalance);
        if (initial.signum() > 0) {
            transfers.topup(id, initial);
        }
        return id;
    }

    private BigDecimal balance(UUID id) {
        return accounts.get(id).getBalance();
    }

    private long entriesCount(UUID accountId) {
        return jdbc.sql("SELECT count(*) FROM ledger_entries WHERE account_id = :id")
                .param("id", accountId).query(Long.class).single();
    }
}