package io.github.xoage.marketplace.payment.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

public final class ConcurrentRunner {

    private ConcurrentRunner() { }

    /**
     * Запускает все задачи одновременно, по одному потоку на задачу:
     * все потоки сначала готовятся у стартовой линии, потом по команде бегут разом.
     */
    public static <T> List<Attempt<T>> runAll(List<Callable<T>> tasks) throws Exception {
        int n = tasks.size();
        ExecutorService pool = Executors.newFixedThreadPool(n); // потоков ровно столько, сколько задач
        try {
            CountDownLatch ready = new CountDownLatch(n);
            CountDownLatch start = new CountDownLatch(1);

            List<Future<Attempt<T>>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        return new Attempt<T>(task.call(), null);
                    } catch (Throwable e) {
                        return new Attempt<T>(null, e);
                    }
                }));
            }

            assertThat(ready.await(10, SECONDS)).as("все потоки дошли до старта").isTrue();
            start.countDown();

            List<Attempt<T>> result = new ArrayList<>();
            for (Future<Attempt<T>> f : futures) {
                result.add(f.get(60, SECONDS));
            }
            return result;
        } finally {
            pool.shutdownNow();
        }
    }
}
