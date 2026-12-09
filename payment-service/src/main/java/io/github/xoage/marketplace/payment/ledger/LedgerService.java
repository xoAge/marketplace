package io.github.xoage.marketplace.payment.ledger;

import io.github.xoage.marketplace.payment.account.AccountNotFoundException;
import io.github.xoage.marketplace.payment.account.AccountRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class LedgerService {

    private static final int MAX_LIMIT = 100;

    private final LedgerEntryRepository entries;
    private final AccountRepository accounts;

    public LedgerService(LedgerEntryRepository entries, AccountRepository accounts) {
        this.entries = entries;
        this.accounts = accounts;
    }

    /** Возвращает до limit записей и, если есть следующая страница, внутри Page её курсор.*/
    @Transactional(readOnly = true)
    public Page history(UUID accountId, Integer limit, Long before) {
        if (!accounts.existsById(accountId)) {
            throw new AccountNotFoundException(accountId);
        }
        int size = Math.min(Math.max(limit == null ? 20 : limit, 1), MAX_LIMIT);
        long cursor = before == null ? Long.MAX_VALUE : before;

        // Просим на одну запись больше: узнаём, есть ли следующая страница
        List<LedgerEntry> rows = entries.findPage(accountId, cursor, PageRequest.of(0, size + 1));
        boolean hasMore = rows.size() > size;
        List<LedgerEntry> items = hasMore ? rows.subList(0, size) : rows;
        Long next = hasMore ? items.get(items.size() - 1).getId() : null;
        return new Page(items, next);
    }

    public record Page(List<LedgerEntry> items, Long nextBefore) { }
}