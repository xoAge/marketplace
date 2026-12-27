package io.github.xoage.marketplace.e2e;

import java.time.Duration;
import java.util.function.BooleanSupplier;

final class Await {

    static void until(String what, Duration timeout, BooleanSupplier condition) {
        long deadline = System.nanoTime() + timeout.toNanos();
        RuntimeException last = null;
        while (System.nanoTime() < deadline) {
            try {
                if (condition.getAsBoolean()) {
                    return;
                }
                last = null;
            } catch (RuntimeException e) {
                last = e;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Прервано при ожидании: " + what, e);
            }
        }
        throw new AssertionError("Не дождались за " + timeout + ": " + what, last);
    }

    private Await() {
    }
}