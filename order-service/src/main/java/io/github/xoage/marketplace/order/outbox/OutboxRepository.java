package io.github.xoage.marketplace.order.outbox;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxMessage, UUID> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO outbox (id, aggregate_id, topic, message_key, type, payload, created_at)
            VALUES (:id, :aggregateId, :topic, :key, :type, :payload, :now)
            """)
    int insert(@Param("id") UUID id,
               @Param("aggregateId") UUID aggregateId,
               @Param("topic") String topic,
               @Param("key") String key,
               @Param("type") String type,
               @Param("payload") String payload,
               @Param("now") Instant now);
}
