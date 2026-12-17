package io.github.xoage.marketplace.inventory.support;

import java.util.concurrent.Callable;

/** Результат одной попытки: значение или ошибка*/
public record Attempt<T>(T value, Throwable error) {

    public static <T> Attempt<T> run(Callable<T> task) {
        try {
            return new Attempt<>(task.call(), null);
        } catch (Throwable t) {
            return new Attempt<>(null, t);
        }
    }

    public boolean ok() {
        return error == null;
    }
}
