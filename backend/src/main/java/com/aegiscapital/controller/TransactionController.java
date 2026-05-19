package com.aegiscapital.controller;

import com.aegiscapital.controller.TransactionDTOs.*;
import com.aegiscapital.entity.Account;
import com.aegiscapital.entity.Transaction;
import com.aegiscapital.service.TransactionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * REST API for Aegis Capital Transaction Management.
 *
 * <pre>
 * POST   /api/v1/accounts                           – Create account
 * GET    /api/v1/accounts/{id}                      – Get account
 * GET    /api/v1/accounts/{id}/balance              – Get balance
 * POST   /api/v1/accounts/{id}/deposit              – Deposit
 * POST   /api/v1/accounts/{id}/withdraw             – Withdraw
 * POST   /api/v1/accounts/{id}/transfer             – Transfer
 * GET    /api/v1/accounts/{id}/transactions         – Transaction history (paged)
 * GET    /api/v1/accounts/{id}/transactions/range   – Date-range history
 * </pre>
 */
@Slf4j
@RestController
@CrossOrigin(origins = "http://localhost:4200")
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;
    public TransactionController(TransactionService transactionService) {
    this.transactionService = transactionService;
    }

    // ── Account management ───────────────────────────────────────────────────

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request) {
        Account account = transactionService.createAccount(
                request.accountNumber(), request.ownerName(), request.initialDeposit());
        return ResponseEntity.status(HttpStatus.CREATED).body(toAccountResponse(account));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable Long id) {
        return ResponseEntity.ok(toAccountResponse(transactionService.getAccount(id)));
    }

    @GetMapping("/{id}/balance")
    public ResponseEntity<BalanceResponse> getBalance(@PathVariable Long id) {
        Account account = transactionService.getAccount(id);
        return ResponseEntity.ok(new BalanceResponse(
                account.getId(), account.getAccountNumber(), account.getBalance()));
    }

    // ── Transactions ─────────────────────────────────────────────────────────

    @PostMapping("/{id}/deposit")
    public ResponseEntity<TransactionResponse> deposit(
            @PathVariable Long id,
            @Valid @RequestBody DepositRequest request) {
        Transaction txn = transactionService.deposit(id, request.amount(), request.description());
        return ResponseEntity.status(HttpStatus.CREATED).body(toTransactionResponse(txn));
    }

    @PostMapping("/{id}/withdraw")
    public ResponseEntity<TransactionResponse> withdraw(
            @PathVariable Long id,
            @Valid @RequestBody WithdrawRequest request) {
        Transaction txn = transactionService.withdraw(id, request.amount(), request.description());
        return ResponseEntity.status(HttpStatus.CREATED).body(toTransactionResponse(txn));
    }

    @PostMapping("/{id}/transfer")
    public ResponseEntity<TransactionResponse> transfer(
            @PathVariable Long id,
            @Valid @RequestBody TransferRequest request) {
        Transaction txn = transactionService.transfer(
                id, request.targetAccountId(), request.amount(), request.description());
        return ResponseEntity.status(HttpStatus.CREATED).body(toTransactionResponse(txn));
    }

    // ── History ──────────────────────────────────────────────────────────────

    @GetMapping("/{id}/transactions")
    public ResponseEntity<Page<TransactionResponse>> getHistory(
            @PathVariable Long id,
            @PageableDefault(size = 20, sort = "timestamp") Pageable pageable) {
        return ResponseEntity.ok(
                transactionService.getTransactionHistory(id, pageable)
                                  .map(this::toTransactionResponse));
    }

    @GetMapping("/{id}/transactions/range")
    public ResponseEntity<List<TransactionResponse>> getHistoryByDateRange(
            @PathVariable Long id,
            @RequestParam String from,
            @RequestParam String to) {
        LocalDateTime fromDt = LocalDateTime.parse(from, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        LocalDateTime toDt   = LocalDateTime.parse(to,   DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        return ResponseEntity.ok(
                transactionService.getTransactionsByDateRange(id, fromDt, toDt)
                                  .stream()
                                  .map(this::toTransactionResponse)
                                  .toList());
    }

    // ── Mappers ──────────────────────────────────────────────────────────────

    private AccountResponse toAccountResponse(Account a) {
        return new AccountResponse(
                a.getId(), a.getAccountNumber(), a.getOwnerName(),
                a.getBalance(), a.getVersion());
    }

    private TransactionResponse toTransactionResponse(Transaction t) {
        return new TransactionResponse(
                t.getId(),
                t.getType().name(),
                t.getAmount(),
                t.getBalanceAfter(),
                t.getStatus().name(),
                t.getDescription(),
                t.getSourceAccount() != null ? t.getSourceAccount().getId() : null,
                t.getTargetAccount() != null ? t.getTargetAccount().getId() : null,
                t.getTimestamp() != null ? t.getTimestamp().toString() : null
        );
    }
}
