package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.account.*;
import io.github.xoage.marketplace.payment.ledger.Direction;
import io.github.xoage.marketplace.payment.ledger.LedgerEntry;
import io.github.xoage.marketplace.payment.ledger.LedgerEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class TransferService {

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final LedgerEntryRepository ledger;

    public TransferService(AccountRepository accounts, TransferRepository transfers, LedgerEntryRepository ledger) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.ledger = ledger;
    }

    /** Пополнение = перевод с системного счёта. */
    @Transactional
    public Transfer topup(UUID accountId, BigDecimal amount) {
        return execute(TransferType.TOPUP, SystemAccounts.EXTERNAL_WORLD_ID, accountId, amount, null);
    }

    @Transactional
    public Transfer transfer(UUID fromId, UUID toId, BigDecimal amount, String reference) {
        return execute(TransferType.TRANSFER, fromId, toId, amount, reference);
    }

    private Transfer execute(TransferType type, UUID fromId, UUID toId, BigDecimal amount, String reference) {
        if (fromId.equals(toId)) {
            throw new SameAccountException();
        }
        BigDecimal sum = amount.setScale(2); // DTO гарантирует не больше 2 знаков, иначе исключение

        // 1. Блокируем счета в порядке возрастания id, защита от дедлока.
        UUID firstId = fromId.compareTo(toId) < 0 ? fromId : toId;
        UUID secondId = firstId.equals(fromId) ? toId : fromId;
        Account first = lockOrThrow(firstId);
        Account second = lockOrThrow(secondId);
        Account from = first.getId().equals(fromId) ? first : second;
        Account to = (from == first) ? second : first;

        // 2. Бизнес-проверки: под блокировкой, данные актуальны
        if (type == TransferType.TRANSFER
                && (from.getType() != AccountType.WALLET || to.getType() != AccountType.WALLET)) {
            throw new ForbiddenAccountTypeException("Переводы разрешены только между кошельками");
        }
        if (type == TransferType.TOPUP && to.getType() != AccountType.WALLET) {
            throw new ForbiddenAccountTypeException("Пополнять можно только кошелёк");
        }
        if (!from.getCurrency().equals(to.getCurrency())) {
            throw new CurrencyMismatchException(from.getCurrency(), to.getCurrency());
        }

        // 3. Меняем балансы. Нехватка денег бросит исключение, и транзакция откатится.
        from.debit(sum);
        to.credit(sum);

        // 4. Перевод и две проводки. Всё это в одной транзакции с изменением балансов.
        Transfer t = transfers.save(Transfer.create(type, from.getId(), to.getId(), sum, from.getCurrency(), reference));
        ledger.save(LedgerEntry.of(t.getId(), from.getId(), Direction.DEBIT, sum, from.getBalance()));
        ledger.save(LedgerEntry.of(t.getId(), to.getId(), Direction.CREDIT, sum, to.getBalance()));
        return t;
    }

    private Account lockOrThrow(UUID id) {
        return accounts.findByIdForUpdate(id).orElseThrow(() -> new AccountNotFoundException(id));
    }
}