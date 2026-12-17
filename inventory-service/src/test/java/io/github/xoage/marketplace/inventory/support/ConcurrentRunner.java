package io.github.xoage.marketplace.inventory.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntFunction;

/** Запускает задачи одновременно: сначала все потоки готовы, потом общий старт.*/
public final class ConcurrentRunner {

    private ConcurrentRunner() {
    }

    public static <T> List<Attempt<T>> runAll(int count, IntFunction<Callable<T>> factory) {
        List<Callable<T>> tasks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            tasks.add(factory.apply(i));
        }
        return runAll(tasks);
    }

    /** Порядок результатов совпадает с порядком задач.*/
    public static <T> List<Attempt<T>> runAll(List<Callable<T>> tasks) {
        int n = tasks.size();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch ready = new CountDownLatch(n);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Attempt<T>>> futures = new ArrayList<>(n);
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return Attempt.run(task);
                }));
            }
            if (!ready.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Потоки не успели подготовиться");
            }
            start.countDown();
            List<Attempt<T>> results = new ArrayList<>(n);
            for (Future<Attempt<T>> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Конкурентный прогон не завершился (дедлок или зависание?)", e);
        } finally {
            pool.shutdownNow();
        }
    }
}