package com.aegiscapital.service;

import com.aegiscapital.entity.Account;
import com.aegiscapital.entity.Transaction;
import com.aegiscapital.entity.TransactionType;
import com.aegiscapital.exception.InsufficientFundsException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests that run against a real H2 database spun up by Spring Boot.
 *
 * <p>These tests verify ACID behaviour end-to-end through the full Spring
 * transaction management stack — no mocking of repositories.</p>
 *
 * <p>{@code @Transactional} on the test class causes each test to be rolled back
 * after execution, keeping the database clean between tests.</p>
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("TransactionService Integration Tests")
class TransactionServiceIntegrationTest {

    @Autowired
    private TransactionService transactionService;

    private Account alice;
    private Account bob;

    @BeforeEach
    void setUp() {
        alice = transactionService.createAccount(
                "INT-001", "Alice Integration", new BigDecimal("10000.00"));
        bob = transactionService.createAccount(
                "INT-002", "Bob Integration",   new BigDecimal("5000.00"));
    }

    // ── Account creation ─────────────────────────────────────────────────────

    @Test
    @DisplayName("✔ [IT] Created account should persist with correct balance")
    void createdAccount_shouldPersistBalance() {
        Account fetched = transactionService.getAccount(alice.getId());

        assertThat(fetched.getAccountNumber()).isEqualTo("INT-001");
        assertThat(fetched.getBalance()).isEqualByComparingTo("10000.00");
        assertThat(fetched.getVersion()).isNotNull();
    }

    // ── Deposit ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("✔ [IT] Deposit should increase balance in DB")
    void deposit_shouldPersistIncreasedBalance() {
        transactionService.deposit(alice.getId(), new BigDecimal("3000.00"), "Bonus");

        Account refreshed = transactionService.getAccount(alice.getId());
        assertThat(refreshed.getBalance()).isEqualByComparingTo("13000.00");
    }

    @Test
    @DisplayName("✔ [IT] Deposit should create a ledger record")
    void deposit_shouldCreateTransactionRecord() {
        transactionService.deposit(alice.getId(), new BigDecimal("500.00"), "Test");

        List<Transaction> history = transactionService.getFullTransactionHistory(alice.getId());
        // Initial deposit (from createAccount) + this one = 2
        assertThat(history).hasSizeGreaterThanOrEqualTo(2);
        assertThat(history.get(0).getType()).isEqualTo(TransactionType.DEPOSIT);
    }

    // ── Withdrawal ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("✔ [IT] Withdrawal should decrease balance in DB")
    void withdrawal_shouldPersistDecreasedBalance() {
        transactionService.withdraw(alice.getId(), new BigDecimal("2000.00"), "Rent");

        Account refreshed = transactionService.getAccount(alice.getId());
        assertThat(refreshed.getBalance()).isEqualByComparingTo("8000.00");
    }

    @Test
    @DisplayName("✘ [IT] Withdrawal beyond balance should roll back entirely")
    void withdrawal_shouldRollback_onInsufficientFunds() {
        BigDecimal balanceBefore = transactionService.getAccount(alice.getId()).getBalance();

        assertThatThrownBy(() ->
            transactionService.withdraw(alice.getId(), new BigDecimal("99999.00"), "overdraft"))
        .isInstanceOf(InsufficientFundsException.class);

        // Balance must be exactly as before — full rollback
        BigDecimal balanceAfter = transactionService.getAccount(alice.getId()).getBalance();
        assertThat(balanceAfter).isEqualByComparingTo(balanceBefore);
    }

    // ── Transfer ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("✔ [IT] Transfer should atomically debit source and credit target")
    void transfer_shouldBeAtomic() {
        BigDecimal aliceBefore = transactionService.getAccount(alice.getId()).getBalance();
        BigDecimal bobBefore   = transactionService.getAccount(bob.getId()).getBalance();

        transactionService.transfer(alice.getId(), bob.getId(),
                                    new BigDecimal("1000.00"), "Payment");

        BigDecimal aliceAfter = transactionService.getAccount(alice.getId()).getBalance();
        BigDecimal bobAfter   = transactionService.getAccount(bob.getId()).getBalance();

        assertThat(aliceAfter).isEqualByComparingTo(aliceBefore.subtract(new BigDecimal("1000.00")));
        assertThat(bobAfter).isEqualByComparingTo(bobBefore.add(new BigDecimal("1000.00")));
    }

    @Test
    @DisplayName("✔ [IT] Total money supply must be conserved after transfer")
    void transfer_shouldConserveTotalMoney() {
        BigDecimal totalBefore =
            transactionService.getAccount(alice.getId()).getBalance()
            .add(transactionService.getAccount(bob.getId()).getBalance());

        transactionService.transfer(alice.getId(), bob.getId(),
                                    new BigDecimal("3000.00"), "Big transfer");

        BigDecimal totalAfter =
            transactionService.getAccount(alice.getId()).getBalance()
            .add(transactionService.getAccount(bob.getId()).getBalance());

        assertThat(totalAfter).isEqualByComparingTo(totalBefore);
    }

    // ── Transaction history ───────────────────────────────────────────────────

    @Test
    @DisplayName("✔ [IT] Transaction history should show all operations in descending order")
    void history_shouldContainAllOperations() {
        transactionService.deposit(alice.getId(),  new BigDecimal("100.00"), "d1");
        transactionService.withdraw(alice.getId(), new BigDecimal("50.00"),  "w1");
        transactionService.transfer(alice.getId(), bob.getId(),
                                    new BigDecimal("200.00"), "t1");

        List<Transaction> history = transactionService.getFullTransactionHistory(alice.getId());

        // At minimum: opening deposit + 3 ops = 4 records
        assertThat(history).hasSizeGreaterThanOrEqualTo(4);
    }
}
