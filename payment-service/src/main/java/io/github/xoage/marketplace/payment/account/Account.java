package io.github.xoage.marketplace.payment.account;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false, length = 64)
    private String ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AccountType type;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Account() { } // JPA

    public static Account newWallet(String ownerId, String currency) {
        Account a = new Account();
        a.id = UUID.randomUUID();
        a.ownerId = ownerId;
        a.type = AccountType.WALLET;
        a.currency = currency;
        a.balance = new BigDecimal("0.00");
        a.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS); // PostgreSQL
        return a;
    }

    public UUID getId() { return id; }
    public String getOwnerId() { return ownerId; }
    public AccountType getType() { return type; }
    public String getCurrency() { return currency; }
    public BigDecimal getBalance() { return balance; }
    public Instant getCreatedAt() { return createdAt; }
}