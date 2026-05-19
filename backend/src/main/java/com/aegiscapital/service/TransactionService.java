package com.aegiscapital.service;

import com.aegiscapital.entity.Account;
import com.aegiscapital.entity.Transaction;
import com.aegiscapital.entity.TransactionType;
import com.aegiscapital.exception.AccountNotFoundException;
import com.aegiscapital.exception.ConcurrentTransactionException;
import com.aegiscapital.exception.DuplicateAccountException;
import com.aegiscapital.exception.InsufficientFundsException;
import com.aegiscapital.exception.TransactionException;
import com.aegiscapital.repository.AccountRepository;
import com.aegiscapital.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Core banking service for Aegis Capital.
 *
 * <h2>ACID guarantees</h2>
 * <ul>
 *   <li><b>Atomicity</b>   – Every method is wrapped in a single Spring transaction.
 *       If any step fails, the entire operation rolls back automatically.</li>
 *   <li><b>Consistency</b> – Domain invariants (positive balance, non-zero amounts)
 *       are enforced on the entity before the transaction commits.</li>
 *   <li><b>Isolation</b>   – {@code REPEATABLE_READ} prevents non-repeatable reads.
 *       Optimistic locking detects concurrent updates to the same row.</li>
 *   <li><b>Durability</b>  – H2 (dev) / PostgreSQL (prod) flush to disk on commit.</li>
 * </ul>
 *
 * <h2>Optimistic locking flow</h2>
 * <ol>
 *   <li>Thread A reads Account version=5, Thread B reads Account version=5.</li>
 *   <li>Thread A debits balance, increments version to 6, commits.</li>
 *   <li>Thread B attempts commit with version=5 → Hibernate detects mismatch →
 *       throws {@link OptimisticLockingFailureException} → Spring rolls back.</li>
 *   <li>Caller receives a {@link ConcurrentTransactionException} and can retry.</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);
    private final AccountRepository    accountRepository;
    private final TransactionRepository transactionRepository;

    public TransactionService(AccountRepository accountRepository,
                          TransactionRepository transactionRepository) {
    this.accountRepository = accountRepository;
    this.transactionRepository = transactionRepository;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Account management
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Opens a new bank account.
     *
     * @throws DuplicateAccountException if {@code accountNumber} is already taken
     */
    @Transactional(rollbackFor = Exception.class)
    public Account createAccount(String accountNumber, String ownerName, BigDecimal initialDeposit) {
        log.info("Creating account: accountNumber={}, owner={}", accountNumber, ownerName);

        if (accountRepository.existsByAccountNumber(accountNumber)) {
            throw new DuplicateAccountException(
                "Account number already exists: " + accountNumber);
        }
        if (initialDeposit.compareTo(BigDecimal.ZERO) < 0) {
            throw new TransactionException("Initial deposit cannot be negative");
        }

        Account account = new Account(accountNumber, ownerName, initialDeposit);
        account = accountRepository.save(account);

        // Record the opening deposit in the ledger
        if (initialDeposit.compareTo(BigDecimal.ZERO) > 0) {
            Transaction txn = Transaction.deposit(account, initialDeposit, "Account opening deposit");
            transactionRepository.save(txn);
        }

        log.info("Account created: id={}, balance={}", account.getId(), account.getBalance());
        return account;
    }

    /**
     * Retrieves an account by its numeric ID.
     *
     * @throws AccountNotFoundException if no account with that ID exists
     */
    @Transactional(readOnly = true)
    public Account getAccount(Long accountId) {
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountId));
    }

    /**
     * Retrieves an account by its human-readable account number.
     */
    @Transactional(readOnly = true)
    public Account getAccountByNumber(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(
                    "Account not found: " + accountNumber));
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Deposit
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Credits money to an account.
     *
     * <p><b>Atomicity:</b> if the transaction record insert fails, the balance
     * credit is rolled back too — the account and ledger are always in sync.</p>
     *
     * @param accountId  target account
     * @param amount     must be &gt; 0
     * @param description free-text memo (e.g. "Salary credit")
     * @return the persisted {@link Transaction} record
     * @throws ConcurrentTransactionException if a concurrent update was detected
     */
    @Transactional(
        isolation  = Isolation.REPEATABLE_READ,
        rollbackFor = Exception.class
    )
    public Transaction deposit(Long accountId, BigDecimal amount, String description) {
        validatePositiveAmount(amount, "Deposit");

        try {
            Account account = loadAccountWithLock(accountId);
            account.credit(amount);

            Transaction txn = Transaction.deposit(account, amount, description);
            accountRepository.save(account);
            txn = transactionRepository.save(txn);

            log.info("DEPOSIT  | accountId={} | amount={} | newBalance={}",
                     accountId, amount, account.getBalance());
            return txn;

        } catch (OptimisticLockingFailureException ex) {
            throw new ConcurrentTransactionException(
                "Deposit failed due to a concurrent update on account " + accountId
                    + ". Please retry.", ex);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Withdrawal
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Debits money from an account.
     *
     * <p><b>Consistency:</b> {@link Account#debit(BigDecimal)} enforces that
     * the balance never goes below zero. If the check fails, a
     * {@link InsufficientFundsException} is thrown and the transaction rolls back
     * before touching the database.</p>
     *
     * @throws InsufficientFundsException     if balance &lt; amount
     * @throws ConcurrentTransactionException if optimistic lock conflict detected
     */
    @Transactional(
        isolation  = Isolation.REPEATABLE_READ,
        rollbackFor = Exception.class
    )
    public Transaction withdraw(Long accountId, BigDecimal amount, String description) {
        validatePositiveAmount(amount, "Withdrawal");

        try {
            Account account = loadAccountWithLock(accountId);

            if (account.getBalance().compareTo(amount) < 0) {
                throw new InsufficientFundsException(
                    "Insufficient funds in account " + accountId
                        + ". Available: " + account.getBalance()
                        + ", Requested: " + amount);
            }

            account.debit(amount);
            Transaction txn = Transaction.withdrawal(account, amount, description);
            accountRepository.save(account);
            txn = transactionRepository.save(txn);

            log.info("WITHDRAW | accountId={} | amount={} | newBalance={}",
                     accountId, amount, account.getBalance());
            return txn;

        } catch (OptimisticLockingFailureException ex) {
            throw new ConcurrentTransactionException(
                "Withdrawal failed due to a concurrent update on account " + accountId
                    + ". Please retry.", ex);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Transfer
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Atomically transfers funds from one account to another.
     *
     * <p><b>Atomicity in action:</b> both the debit and credit happen inside a
     * single transaction. If the credit step throws (e.g. DB constraint),
     * Hibernate rolls back the debit too — money is never lost mid-flight.</p>
     *
     * <p><b>Deadlock prevention:</b> accounts are always locked in ascending ID
     * order regardless of which direction the transfer flows, eliminating
     * the classic AB-BA deadlock pattern.</p>
     *
     * @throws TransactionException           if source and target are the same account
     * @throws InsufficientFundsException     if source balance &lt; amount
     * @throws ConcurrentTransactionException if optimistic lock conflict detected
     */
    @Transactional(
        isolation  = Isolation.REPEATABLE_READ,
        rollbackFor = Exception.class
    )
    public Transaction transfer(Long sourceAccountId, Long targetAccountId,
                                BigDecimal amount, String description) {
        validatePositiveAmount(amount, "Transfer");

        if (sourceAccountId.equals(targetAccountId)) {
            throw new TransactionException("Source and target accounts must be different");
        }

        try {
            // Lock ordering: always acquire the lower ID first to prevent deadlocks
            Long firstId  = Math.min(sourceAccountId, targetAccountId);
            Long secondId = Math.max(sourceAccountId, targetAccountId);

            Account first  = loadAccountWithLock(firstId);
            Account second = loadAccountWithLock(secondId);

            Account source = firstId.equals(sourceAccountId) ? first : second;
            Account target = firstId.equals(targetAccountId) ? first : second;

            if (source.getBalance().compareTo(amount) < 0) {
                throw new InsufficientFundsException(
                    "Insufficient funds in account " + sourceAccountId
                        + ". Available: " + source.getBalance()
                        + ", Requested: " + amount);
            }

            source.debit(amount);
            target.credit(amount);

            accountRepository.save(source);
            accountRepository.save(target);

            Transaction txn = Transaction.transfer(source, target, amount, description);
            txn = transactionRepository.save(txn);

            log.info("TRANSFER | from={} | to={} | amount={} | srcBalance={} | tgtBalance={}",
                     sourceAccountId, targetAccountId, amount,
                     source.getBalance(), target.getBalance());
            return txn;

        } catch (OptimisticLockingFailureException ex) {
            throw new ConcurrentTransactionException(
                "Transfer failed due to concurrent update. Please retry.", ex);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Transaction history
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Paginated transaction history for an account (for the REST API).
     */
    @Transactional(readOnly = true)
    public Page<Transaction> getTransactionHistory(Long accountId, Pageable pageable) {
        verifyAccountExists(accountId);
        return transactionRepository.findAllByAccountId(accountId, pageable);
    }

    /**
     * Full transaction history list (for exports and compliance reports).
     */
    @Transactional(readOnly = true)
    public List<Transaction> getFullTransactionHistory(Long accountId) {
        verifyAccountExists(accountId);
        return transactionRepository.findAllByAccountIdList(accountId);
    }

    /**
     * Date-range query for compliance/audit reports.
     */
    @Transactional(readOnly = true)
    public List<Transaction> getTransactionsByDateRange(Long accountId,
                                                         LocalDateTime from,
                                                         LocalDateTime to) {
        verifyAccountExists(accountId);
        if (from.isAfter(to)) {
            throw new TransactionException("'from' date must be before 'to' date");
        }
        return transactionRepository.findByAccountIdAndDateRange(accountId, from, to);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Private helpers
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Loads an account applying an optimistic lock.
     * The version is checked at flush time; a stale read triggers rollback.
     */
    private Account loadAccountWithLock(Long accountId) {
        return accountRepository.findByIdWithOptimisticLock(accountId)
                .orElseThrow(() -> new AccountNotFoundException(
                    "Account not found: " + accountId));
    }

    private void verifyAccountExists(Long accountId) {
        if (!accountRepository.existsById(accountId)) {
            throw new AccountNotFoundException("Account not found: " + accountId);
        }
    }

    private void validatePositiveAmount(BigDecimal amount, String operation) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new TransactionException(operation + " amount must be positive");
        }
    }
}
