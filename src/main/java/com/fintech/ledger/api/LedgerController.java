package com.fintech.ledger.api;

import com.fintech.ledger.api.Dtos.*;
import com.fintech.ledger.transaction.LedgerService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class LedgerController {

    private final LedgerService ledger;

    public LedgerController(LedgerService ledger) {
        this.ledger = ledger;
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse openAccount(@Valid @RequestBody OpenAccountRequest req) {
        return AccountResponse.from(ledger.openAccount(req.ownerName(), req.currency()));
    }

    @GetMapping("/accounts/{accountNumber}")
    public AccountResponse getAccount(@PathVariable String accountNumber) {
        return AccountResponse.from(ledger.getAccount(accountNumber));
    }

    @PostMapping("/accounts/{accountNumber}/freeze")
    public AccountResponse freeze(@PathVariable String accountNumber) {
        return AccountResponse.from(ledger.freezeAccount(accountNumber));
    }

    @GetMapping("/accounts/{accountNumber}/entries")
    public Page<EntryResponse> history(@PathVariable String accountNumber,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        return ledger.history(accountNumber, PageRequest.of(Math.max(page, 0), safeSize))
                .map(EntryResponse::from);
    }

    @PostMapping("/accounts/{accountNumber}/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse deposit(@PathVariable String accountNumber, @Valid @RequestBody MoneyRequest req) {
        return TransactionResponse.from(
                ledger.deposit(req.reference(), accountNumber, req.amount(), req.description()));
    }

    @PostMapping("/accounts/{accountNumber}/withdrawals")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse withdraw(@PathVariable String accountNumber, @Valid @RequestBody MoneyRequest req) {
        return TransactionResponse.from(
                ledger.withdraw(req.reference(), accountNumber, req.amount(), req.description()));
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse transfer(@Valid @RequestBody TransferRequest req) {
        return TransactionResponse.from(ledger.transfer(req.reference(), req.fromAccount(), req.toAccount(),
                req.amount(), req.description()));
    }
}
