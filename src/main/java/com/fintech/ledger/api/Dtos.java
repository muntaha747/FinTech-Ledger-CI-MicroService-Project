package com.fintech.ledger.api;

import com.fintech.ledger.account.Account;
import com.fintech.ledger.transaction.LedgerEntry;
import com.fintech.ledger.transaction.LedgerTransaction;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Request and response shapes for the REST API. */
public final class Dtos {

    private Dtos() {
    }

    // ---------- Requests ----------

    public record OpenAccountRequest(
            @NotBlank @Size(max = 120) String ownerName,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter code like CAD") String currency) {
    }

    public record MoneyRequest(
            @NotBlank @Size(max = 64) String reference,
            @NotNull @DecimalMin(value = "0.01") BigDecimal amount,
            @Size(max = 255) String description) {
    }

    public record TransferRequest(
            @NotBlank @Size(max = 64) String reference,
            @NotBlank String fromAccount,
            @NotBlank String toAccount,
            @NotNull @DecimalMin(value = "0.01") BigDecimal amount,
            @Size(max = 255) String description) {
    }

    // ---------- Responses ----------

    public record AccountResponse(String accountNumber, String ownerName, String currency,
                                  BigDecimal balance, String status, Instant createdAt) {
        public static AccountResponse from(Account a) {
            return new AccountResponse(a.getAccountNumber(), a.getOwnerName(), a.getCurrency(),
                    a.getBalance(), a.getStatus().name(), a.getCreatedAt());
        }
    }

    public record EntryResponse(Long id, String transactionReference, String accountNumber,
                                String direction, BigDecimal amount, BigDecimal balanceAfter, Instant createdAt) {
        public static EntryResponse from(LedgerEntry e) {
            return new EntryResponse(e.getId(), e.getTransaction().getReference(),
                    e.getAccount().getAccountNumber(), e.getDirection().name(), e.getAmount(),
                    e.getBalanceAfter(), e.getCreatedAt());
        }
    }

    public record TransactionResponse(Long id, String reference, String type, BigDecimal amount,
                                      String currency, String description, Instant createdAt,
                                      List<EntryResponse> entries) {
        public static TransactionResponse from(LedgerTransaction t) {
            return new TransactionResponse(t.getId(), t.getReference(), t.getType().name(), t.getAmount(),
                    t.getCurrency(), t.getDescription(), t.getCreatedAt(),
                    t.getEntries().stream().map(EntryResponse::from).toList());
        }
    }
}
