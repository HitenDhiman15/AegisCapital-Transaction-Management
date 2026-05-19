package com.aegiscapital.controller;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * All REST request/response DTOs for the transaction management API.
 * Using Java records for immutability.
 */
public final class TransactionDTOs {

    private TransactionDTOs() {}

    // ── Requests ─────────────────────────────────────────────────────────────

    public record CreateAccountRequest(
            @NotBlank(message = "Account number is required")
            String accountNumber,

            @NotBlank(message = "Owner name is required")
            String ownerName,

            @NotNull @DecimalMin(value = "0.00", message = "Initial deposit cannot be negative")
            BigDecimal initialDeposit
    ) {}

    public record DepositRequest(
            @NotNull @DecimalMin(value = "0.01", message = "Deposit amount must be positive")
            BigDecimal amount,

            String description
    ) {}

    public record WithdrawRequest(
            @NotNull @DecimalMin(value = "0.01", message = "Withdrawal amount must be positive")
            BigDecimal amount,

            String description
    ) {}

    public record TransferRequest(
            @NotNull(message = "Target account ID is required")
            Long targetAccountId,

            @NotNull @DecimalMin(value = "0.01", message = "Transfer amount must be positive")
            BigDecimal amount,

            String description
    ) {}

    // ── Responses ────────────────────────────────────────────────────────────

    public record AccountResponse(
            Long        id,
            String      accountNumber,
            String      ownerName,
            BigDecimal  balance,
            Long        version
    ) {}

    public record TransactionResponse(
            Long   id,
            String type,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String status,
            String description,
            Long   sourceAccountId,
            Long   targetAccountId,
            String timestamp
    ) {}

    public record BalanceResponse(
            Long       accountId,
            String     accountNumber,
            BigDecimal balance
    ) {}
}
