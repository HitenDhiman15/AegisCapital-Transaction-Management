package com.aegiscapital.service;

import com.aegiscapital.entity.Account;
import com.aegiscapital.entity.Transaction;
import com.aegiscapital.entity.TransactionStatus;
import com.aegiscapital.entity.TransactionType;
import com.aegiscapital.exception.*;
import com.aegiscapital.repository.AccountRepository;
import com.aegiscapital.repository.TransactionRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

/**
 * Unit tests for {@link TransactionService}.
 *
 * <p>Uses Mockito to isolate the service from the database.
 * Every test follows the <b>Arrange → Act → Assert</b> (AAA) pattern.</p>
 *
 * <h2>Test categories</h2>
 * <ul>
 *   <li>Account creation – happy path, duplicate, negative balance</li>
 *   <li>Deposit – happy path, invalid amounts, account not found</li>
 *   <li>Withdrawal – happy path, insufficient funds, optimistic lock conflict</li>
 *   <li>Transfer – happy path, same-account, not found, race condition</li>
 *   <li>Transaction history – paged and date-range queries</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TransactionService Unit Tests")
class TransactionServiceTest {

    // ── Mocks ────────────────────────────────────────────────────────────────

    @Mock  private AccountRepository     accountRepository;
    @Mock  private TransactionRepository transactionRepository;

    @InjectMocks
    private TransactionService transactionService;

    // ── Fixtures ─────────────────────────────────────────────────────────────

    private Account alice;
    private Account bob;

    @BeforeEach
    void setUp() {
        alice = new Account("ACC-001", "Alice", new BigDecimal("5000.00"));
        setId(alice, 1L);

        bob = new Account("ACC-002", "Bob", new BigDecimal("2000.00"));
        setId(bob, 2L);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Account Creation Tests
    // ════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("createAccount()")
    class CreateAccountTests {

        @Test
        @DisplayName("✔ Should create account with positive initial deposit")
        void shouldCreateAccount_happyPath() {
            // Arrange
            given(accountRepository.existsByAccountNumber("ACC-001")).willReturn(false);
            given(accountRepository.save(any(Account.class))).willReturn(alice);
            given(transactionRepository.save(any(Transaction.class)))
                .willAnswer(inv -> inv.getArgument(0));

            // Act
            Account result = transactionService.createAccount(
                "ACC-001", "Alice", new BigDecimal("5000.00"));

            // Assert
            assertThat(result.getAccountNumber()).isEqualTo("ACC-001");
            assertThat(result.getOwnerName()).isEqualTo("Alice");
            assertThat(result.getBalance()).isEqualByComparingTo("5000.00");

            then(accountRepository).should(times(1)).save(any(Account.class));
            then(transactionRepository).should(times(1)).save(any(Transaction.class));
        }

        @Test
        @DisplayName("✔ Should create account with zero initial deposit (no txn record)")
        void shouldCreateAccount_zeroDeposit_noTransactionSaved() {
            Account emptyAccount = new Account("ACC-003", "Carol", BigDecimal.ZERO);
            setId(emptyAccount, 3L);

            given(accountRepository.existsByAccountNumber("ACC-003")).willReturn(false);
            given(accountRepository.save(any(Account.class))).willReturn(emptyAccount);

            transactionService.createAccount("ACC-003", "Carol", BigDecimal.ZERO);

            // No deposit → no Transaction record should be persisted
            then(transactionRepository).should(never()).save(any(Transaction.class));
        }

        @Test
        @DisplayName("✘ Should throw DuplicateAccountException for duplicate account number")
        void shouldThrow_whenAccountNumberAlreadyExists() {
            given(accountRepository.existsByAccountNumber("ACC-001")).willReturn(true);

            assertThatThrownBy(() ->
                transactionService.createAccount("ACC-001", "Eve", new BigDecimal("1000.00"))
            )
            .isInstanceOf(DuplicateAccountException.class)
            .hasMessageContaining("ACC-001");

            then(accountRepository).should(never()).save(any());
        }

        @Test
        @DisplayName("✘ Should throw TransactionException for negative initial deposit")
        void shouldThrow_whenInitialDepositIsNegative() {
            given(accountRepository.existsByAccountNumber("ACC-NEW")).willReturn(false);

            assertThatThrownBy(() ->
                transactionService.createAccount("ACC-NEW", "Dan", new BigDecimal("-100.00"))
            )
            .isInstanceOf(TransactionException.class)
            .hasMessageContaining("negative");

            then(accountRepository).should(never()).save(any());
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Deposit Tests
    // ════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("deposit()")
    class DepositTests {

        @Test
        @DisplayName("✔ Should credit balance and persist transaction record")
        void shouldDeposit_happyPath() {
            // Arrange
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.save(alice)).willReturn(alice);
            Transaction savedTxn = Transaction.deposit(alice, new BigDecimal("1000.00"), "Test deposit");
            given(transactionRepository.save(any())).willReturn(savedTxn);

            // Act
            Transaction result = transactionService.deposit(1L, new BigDecimal("1000.00"), "Test deposit");

            // Assert
            assertThat(alice.getBalance()).isEqualByComparingTo("6000.00");
            assertThat(result.getType()).isEqualTo(TransactionType.DEPOSIT);
            assertThat(result.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
            then(accountRepository).should().save(alice);
        }

        @Test
        @DisplayName("✘ Should throw AccountNotFoundException when account missing")
        void shouldThrow_whenAccountNotFound() {
            given(accountRepository.findByIdWithOptimisticLock(99L)).willReturn(Optional.empty());

            assertThatThrownBy(() ->
                transactionService.deposit(99L, new BigDecimal("500.00"), "deposit"))
            .isInstanceOf(AccountNotFoundException.class)
            .hasMessageContaining("99");
        }

        @Test
        @DisplayName("✘ Should throw TransactionException for zero amount")
        void shouldThrow_whenAmountIsZero() {
            assertThatThrownBy(() ->
                transactionService.deposit(1L, BigDecimal.ZERO, "zero deposit"))
            .isInstanceOf(TransactionException.class)
            .hasMessageContaining("positive");
        }

        @Test
        @DisplayName("✘ Should throw TransactionException for negative amount")
        void shouldThrow_whenAmountIsNegative() {
            assertThatThrownBy(() ->
                transactionService.deposit(1L, new BigDecimal("-50.00"), "bad deposit"))
            .isInstanceOf(TransactionException.class);
        }

        @Test
        @DisplayName("✘ Should wrap OptimisticLockingFailureException as ConcurrentTransactionException")
        void shouldThrow_onOptimisticLockConflict() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.save(alice))
                .willThrow(new OptimisticLockingFailureException("version conflict"));

            assertThatThrownBy(() ->
                transactionService.deposit(1L, new BigDecimal("100.00"), "concurrent deposit"))
            .isInstanceOf(ConcurrentTransactionException.class)
            .hasMessageContaining("concurrent update")
            .hasMessageContaining("retry");
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Withdrawal Tests
    // ════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("withdraw()")
    class WithdrawTests {

        @Test
        @DisplayName("✔ Should debit balance and persist transaction record")
        void shouldWithdraw_happyPath() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.save(alice)).willReturn(alice);
            given(transactionRepository.save(any()))
                .willAnswer(inv -> inv.getArgument(0));

            Transaction result = transactionService.withdraw(1L, new BigDecimal("1000.00"), "ATM");

            assertThat(alice.getBalance()).isEqualByComparingTo("4000.00");
            assertThat(result.getType()).isEqualTo(TransactionType.WITHDRAWAL);
        }

        @Test
        @DisplayName("✘ Should throw InsufficientFundsException when balance too low")
        void shouldThrow_whenInsufficientFunds() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));

            assertThatThrownBy(() ->
                transactionService.withdraw(1L, new BigDecimal("9999.00"), "overdraft"))
            .isInstanceOf(InsufficientFundsException.class)
            .hasMessageContaining("Insufficient funds")
            .hasMessageContaining("5000.00");
        }

        @Test
        @DisplayName("✔ Should allow withdrawal equal to exact balance (boundary case)")
        void shouldWithdraw_exactBalance() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.save(alice)).willReturn(alice);
            given(transactionRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            transactionService.withdraw(1L, new BigDecimal("5000.00"), "Close account");

            assertThat(alice.getBalance()).isEqualByComparingTo("0.00");
        }

        @Test
        @DisplayName("✘ Should throw ConcurrentTransactionException on version conflict")
        void shouldThrow_onOptimisticLockConflict() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.save(alice))
                .willThrow(new OptimisticLockingFailureException("stale"));

            assertThatThrownBy(() ->
                transactionService.withdraw(1L, new BigDecimal("100.00"), "race"))
            .isInstanceOf(ConcurrentTransactionException.class);
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Transfer Tests
    // ════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("transfer()")
    class TransferTests {

        @Test
        @DisplayName("✔ Should atomically debit source and credit target")
        void shouldTransfer_happyPath() {
            // Always load the lower ID first (deadlock-prevention ordering)
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.findByIdWithOptimisticLock(2L)).willReturn(Optional.of(bob));
            given(accountRepository.save(any())).willAnswer(inv -> inv.getArgument(0));
            given(transactionRepository.save(any())).willAnswer(inv -> inv.getArgument(0));

            Transaction result = transactionService.transfer(
                1L, 2L, new BigDecimal("500.00"), "Rent");

            assertThat(alice.getBalance()).isEqualByComparingTo("4500.00");
            assertThat(bob.getBalance()).isEqualByComparingTo("2500.00");
            assertThat(result.getType()).isEqualTo(TransactionType.TRANSFER);
            assertThat(result.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        }

        @Test
        @DisplayName("✘ Should throw TransactionException when source equals target")
        void shouldThrow_whenSameAccount() {
            assertThatThrownBy(() ->
                transactionService.transfer(1L, 1L, new BigDecimal("100.00"), "self"))
            .isInstanceOf(TransactionException.class)
            .hasMessageContaining("different");
        }

        @Test
        @DisplayName("✘ Should throw InsufficientFundsException when source has too little")
        void shouldThrow_whenSourceInsufficientFunds() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.findByIdWithOptimisticLock(2L)).willReturn(Optional.of(bob));

            assertThatThrownBy(() ->
                transactionService.transfer(1L, 2L, new BigDecimal("9999.00"), "too much"))
            .isInstanceOf(InsufficientFundsException.class);

            // Bob's balance must be untouched — rollback proof
            assertThat(bob.getBalance()).isEqualByComparingTo("2000.00");
        }

        @Test
        @DisplayName("✘ Should throw AccountNotFoundException when source missing")
        void shouldThrow_whenSourceNotFound() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.empty());

            assertThatThrownBy(() ->
                transactionService.transfer(1L, 2L, new BigDecimal("100.00"), "bad"))
            .isInstanceOf(AccountNotFoundException.class);
        }

        @Test
        @DisplayName("✘ Should throw ConcurrentTransactionException on race condition")
        void shouldThrow_onOptimisticLockConflict() {
            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.findByIdWithOptimisticLock(2L)).willReturn(Optional.of(bob));
            given(accountRepository.save(any()))
                .willThrow(new OptimisticLockingFailureException("concurrent"));

            assertThatThrownBy(() ->
                transactionService.transfer(1L, 2L, new BigDecimal("100.00"), "race"))
            .isInstanceOf(ConcurrentTransactionException.class)
            .hasMessageContaining("retry");
        }

        @Test
        @DisplayName("✔ Transfer does not modify bob when alice has insufficient funds (atomicity)")
        void shouldNotModifyTarget_whenSourceInsufficientFunds() {
            BigDecimal originalBobBalance = bob.getBalance();

            given(accountRepository.findByIdWithOptimisticLock(1L)).willReturn(Optional.of(alice));
            given(accountRepository.findByIdWithOptimisticLock(2L)).willReturn(Optional.of(bob));

            // Force insufficient funds
            assertThatThrownBy(() ->
                transactionService.transfer(1L, 2L, new BigDecimal("99999.00"), "fail"))
            .isInstanceOf(InsufficientFundsException.class);

            // Bob is completely untouched — atomicity guarantee
            assertThat(bob.getBalance()).isEqualByComparingTo(originalBobBalance);
            then(accountRepository).should(never()).save(any());
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Transaction History Tests
    // ════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("getTransactionsByDateRange()")
    class HistoryTests {

        @Test
        @DisplayName("✔ Should return transactions within date range")
        void shouldReturnTransactionsInRange() {
            given(accountRepository.existsById(1L)).willReturn(true);
            Transaction t1 = Transaction.deposit(alice, new BigDecimal("100"), "t1");
            given(transactionRepository.findByAccountIdAndDateRange(
                eq(1L), any(LocalDateTime.class), any(LocalDateTime.class)))
                .willReturn(List.of(t1));

            LocalDateTime from = LocalDateTime.now().minusDays(7);
            LocalDateTime to   = LocalDateTime.now();

            List<Transaction> result =
                transactionService.getTransactionsByDateRange(1L, from, to);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getType()).isEqualTo(TransactionType.DEPOSIT);
        }

        @Test
        @DisplayName("✘ Should throw TransactionException when from is after to")
        void shouldThrow_whenFromAfterTo() {
            given(accountRepository.existsById(1L)).willReturn(true);

            LocalDateTime from = LocalDateTime.now();
            LocalDateTime to   = LocalDateTime.now().minusDays(1);

            assertThatThrownBy(() ->
                transactionService.getTransactionsByDateRange(1L, from, to))
            .isInstanceOf(TransactionException.class)
            .hasMessageContaining("before");
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Helpers
    // ════════════════════════════════════════════════════════════════════════

    /** Reflectively set the id field since Account has no setter for id (JPA-managed). */
    private void setId(Account account, Long id) {
        try {
            var field = Account.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(account, id);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
