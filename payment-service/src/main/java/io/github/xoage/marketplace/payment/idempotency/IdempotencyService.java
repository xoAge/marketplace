package io.github.xoage.marketplace.payment.idempotency;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.function.Supplier;

@Service
public class IdempotencyService {

    /** Готовый к отправке ответ. replayed = true, если это повтор.*/
    public record Result(int status, String body, boolean replayed) { }

    private record Stored(String requestHash, String status, Integer responseStatus, String responseBody) { }

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public IdempotencyService(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /**
     * Выполняет action ровно один раз для пары (scope, key).
     * MANDATORY: внешняя транзакция обязательна, иначе ключ и операция перестанут быть атомарными.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> Result execute(String scope, String key, String requestHash,
                              int successStatus, Supplier<T> action) {

        int inserted = jdbc.sql("""
                        INSERT INTO idempotency_keys (scope, idem_key, request_hash, status)
                        VALUES (:scope, :key, :hash, 'IN_PROGRESS')
                        ON CONFLICT (scope, idem_key) DO NOTHING
                        """)
                .param("scope", scope)
                .param("key", key)
                .param("hash", requestHash)
                .update();

        if (inserted == 1) {
            return executeFirst(scope, key, successStatus, action);
        }
        return replay(scope, key, requestHash);
    }

    private <T> Result executeFirst(String scope, String key, int status, Supplier<T> action) {
        T response = action.get(); // бизнес-ошибка → исключение → откат вместе с ключом
        String body = mapper.writeValueAsString(response);

        jdbc.sql("""
                        UPDATE idempotency_keys
                           SET status = 'COMPLETED', response_status = :status,
                               response_body = :body, completed_at = now()
                         WHERE scope = :scope AND idem_key = :key
                        """)
                .param("status", status)
                .param("body", body)
                .param("scope", scope)
                .param("key", key)
                .update();
        return new Result(status, body, false);
    }

    private Result replay(String scope, String key, String requestHash) {
        // Новый запрос в READ COMMITTED видит запись, которую только что закоммитил конкурент.
        Stored stored = jdbc.sql("""
                        SELECT request_hash, status, response_status, response_body
                          FROM idempotency_keys WHERE scope = :scope AND idem_key = :key
                        """)
                .param("scope", scope)
                .param("key", key)
                .query((rs, i) -> new Stored(rs.getString("request_hash"), rs.getString("status"),
                        rs.getInt("response_status"), rs.getString("response_body")))
                .single();

        if (!stored.requestHash().equals(requestHash)) {
            throw IdempotencyException.reused(key);
        }
        if (!"COMPLETED".equals(stored.status())) {
            throw new IllegalStateException("Ключ " + key + " в статусе " + stored.status());
        }
        return new Result(stored.responseStatus(), stored.responseBody(), true);
    }
}