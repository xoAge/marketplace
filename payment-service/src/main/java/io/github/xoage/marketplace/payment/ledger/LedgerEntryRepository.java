package io.github.xoage.marketplace.payment.ledger;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    /** Keyset-пагинация: используем индекс из V2.*/
    @Query("""
            select e from LedgerEntry e
            where e.accountId = :accountId and e.id < :before
            order by e.id desc
            """)
    List<LedgerEntry> findPage(@Param("accountId") UUID accountId,
                               @Param("before") long before,
                               Pageable pageable);

    /** Сверка: баланс, посчитанный из проводок.*/
    @Query(value = """
            SELECT COALESCE(SUM(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0)
            FROM ledger_entries WHERE account_id = :accountId
            """, nativeQuery = true)
    BigDecimal balanceFromEntries(@Param("accountId") UUID accountId);
}
