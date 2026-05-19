package com.aegiscapital.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a bank account.
 *
 * <p><b>Optimistic Locking:</b> The {@code @Version} field ensures that two
 * concurrent transactions cannot both read the same version, modify the balance,
 * and both commit — the second commit raises {@link jakarta.persistence.OptimisticLockException},
 * triggering an automatic rollback and preventing a lost-update race condition.</p>
 */
@Entity
@Table(name = "accounts")
@Getter
@Setter
@ToString(exclude = "transactions")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Human-readable account number, e.g. "ACC-000001". */
    @NotBlank(message = "Account number is required")
    @Column(name = "account_number", unique = true, nullable = false, length = 20)
    private String accountNumber;

    @NotBlank(message = "Owner name is required")
    @Column(name = "owner_name", nullable = false, length = 100)
    private String ownerName;

    /**
     * Current balance. Uses BigDecimal to avoid floating-point
     * rounding errors — critical for financial calculations.
     */
    @DecimalMin(value = "0.00", message = "Balance cannot be negative")
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal balance = BigDecimal.ZERO;

    /**
     * Optimistic locking version stamp.
     */
    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** All transactions involving this account. */
    @OneToMany(mappedBy = "sourceAccount", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<Transaction> transactions = new ArrayList<>();

    // REQUIRED by Hibernate/JPA
    public Account() {
    }

    public Account(String accountNumber, String ownerName, BigDecimal initialBalance) {
        this.accountNumber = accountNumber;
        this.ownerName = ownerName;
        this.balance = initialBalance;
    }

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    // ── Balance helpers ─────────────────────────────────────────────

    public void credit(BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Credit amount must be positive");
        }
        this.balance = this.balance.add(amount);
    }

    public void debit(BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Debit amount must be positive");
        }

        if (this.balance.compareTo(amount) < 0) {
            throw new IllegalStateException(
                    "Insufficient funds: balance=" + this.balance + ", requested=" + amount);
        }

        this.balance = this.balance.subtract(amount);
    }

    // MANUAL GETTERS (safe fallback if Lombok fails)

    public Long getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Long getVersion() {
        return version;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }
}