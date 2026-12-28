package com.fintech.ledger.transaction;

import com.fintech.ledger.account.Account;
import com.fintech.ledger.account.AccountRepository;
import com.fintech.ledger.error.LedgerException;
import com.fintech.ledger.kafka.LedgerEventProducer; // CHANGE (2026-12-24): Kafka producer
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * All ledger rules live here:
 *  - money is never created or lost: every transaction has equal debits and credits
 *  - an account can't go below zero
 *  - the same reference sent twice runs only once (safe retries)
 *  - accounts are locked while being changed, so parallel requests can't overspend
 */
@Service
public class LedgerService {

    private static final Logger log = LoggerFactory.getLogger(LedgerService.class);

    private final AccountRepository accounts;
    private final LedgerTransactionRepository transactions;
    private final LedgerEntryRepository entries;
    private final MeterRegistry metrics;
    private final LedgerEventProducer events; // CHANGE (2026-12-24): Kafka producer

    public LedgerService(
            AccountRepository accounts,
            LedgerTransactionRepository transactions,
            LedgerEntryRepository entries,
            MeterRegistry metrics,
            LedgerEventProducer events) {

        this.accounts = accounts;
        this.transactions = transactions;
        this.entries = entries;
        this.metrics = metrics;
        this.events = events;
    }

    // ---------------- Accounts ----------------

    @Transactional
    public Account openAccount(String ownerName, String currency) {
        String number;

        do {
            number = "LDG" + UUID.randomUUID()
                    .toString()
                    .replace("-", "")
                    .substring(0, 12)
                    .toUpperCase();

        } while (accounts.existsByAccountNumber(number));

        Account account = accounts.save(
                new Account(
                        number,
                        ownerName.trim(),
                        currency.toUpperCase()
                )
        );

        log.info(
                "Opened account {} ({})",
                number,
                account.getCurrency()
        );

        metrics.counter("ledger.accounts.opened").increment();

        return account;
    }

    @Transactional(readOnly = true)
    public Account getAccount(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .orElseThrow(() ->
                        LedgerException.notFound(
                                "Account " + accountNumber + " not found"
                        )
                );
    }

    // ---------------- FIXED: Log Injection ----------------

    @Transactional
    public Account freezeAccount(String accountNumber) {

        Account account = lock(accountNumber);

        account.freeze();

        // Sanitize user-controlled input before logging
        String safeAccountNumber =
                accountNumber.replaceAll("[\\r\\n]", "_");

        log.warn("Account {} frozen", safeAccountNumber);

        return account;
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntry> history(
            String accountNumber,
            Pageable pageable) {

        getAccount(accountNumber); // 404 if it doesn't exist

        return entries.findByAccountAccountNumberOrderByIdDesc(
                accountNumber,
                pageable
        );
    }

    // ---------------- Money movements ----------------

    @Transactional
    public LedgerTransaction deposit(
            String reference,
            String accountNumber,
            BigDecimal amount,
            String description) {

        Optional<LedgerTransaction> existing = replay(reference);

        if (existing.isPresent()) {
            return existing.get();
        }

        BigDecimal money = normalise(amount);

        Account account = activeAccount(lock(accountNumber));

        LedgerTransaction tx = new LedgerTransaction(
                reference,
                TransactionType.DEPOSIT,
                money,
                account.getCurrency(),
                description
        );

        post(
                tx,
                account,
                EntryDirection.CREDIT,
                money
        );

        return save(tx);
    }

    @Transactional
    public LedgerTransaction withdraw(
            String reference,
            String accountNumber,
            BigDecimal amount,
            String description) {

        Optional<LedgerTransaction> existing = replay(reference);

        if (existing.isPresent()) {
            return existing.get();
        }

        BigDecimal money = normalise(amount);

        Account account = activeAccount(lock(accountNumber));

        requireFunds(account, money);

        LedgerTransaction tx = new LedgerTransaction(
                reference,
                TransactionType.WITHDRAWAL,
                money,
                account.getCurrency(),
                description
        );

        post(
                tx,
                account,
                EntryDirection.DEBIT,
                money
        );

        return save(tx);
    }

    @Transactional
    public LedgerTransaction transfer(
            String reference,
            String fromNumber,
            String toNumber,
            BigDecimal amount,
            String description) {

        Optional<LedgerTransaction> existing = replay(reference);

        if (existing.isPresent()) {
            return existing.get();
        }

        if (fromNumber.equals(toNumber)) {
            throw LedgerException.unprocessable(
                    "Cannot transfer to the same account"
            );
        }

        BigDecimal money = normalise(amount);

        // Always lock in the same order (alphabetical).
        // Two opposite transfers then can't deadlock.

        boolean fromFirst = fromNumber.compareTo(toNumber) < 0;

        Account first = lock(
                fromFirst ? fromNumber : toNumber
        );

        Account second = lock(
                fromFirst ? toNumber : fromNumber
        );

        Account from = activeAccount(
                fromFirst ? first : second
        );

        Account to = activeAccount(
                fromFirst ? second : first
        );

        if (!from.getCurrency().equals(to.getCurrency())) {
            throw LedgerException.unprocessable(
                    "Currency mismatch: "
                            + from.getCurrency()
                            + " vs "
                            + to.getCurrency()
            );
        }

        requireFunds(from, money);

        LedgerTransaction tx = new LedgerTransaction(
                reference,
                TransactionType.TRANSFER,
                money,
                from.getCurrency(),
                description
        );

        post(
                tx,
                from,
                EntryDirection.DEBIT,
                money
        );

        post(
                tx,
                to,
                EntryDirection.CREDIT,
                money
        );

        return save(tx);
    }

    // ---------------- Helpers ----------------

    /**
     * If this reference was already processed,
     * return the earlier result instead of charging again.
     */
    private Optional<LedgerTransaction> replay(String reference) {

        Optional<LedgerTransaction> existing =
                transactions.findByReference(reference);

        existing.ifPresent(tx -> {

            log.info(
                    "Duplicate request {} - returning existing transaction {}",
                    reference,
                    tx.getId()
            );

            metrics.counter(
                    "ledger.transactions.replayed"
            ).increment();
        });

        return existing;
    }

    private Account lock(String accountNumber) {

        return accounts.findForUpdate(accountNumber)
                .orElseThrow(() ->
                        LedgerException.notFound(
                                "Account " + accountNumber + " not found"
                        )
                );
    }

    private Account activeAccount(Account account) {

        if (!account.isActive()) {
            throw LedgerException.conflict(
                    "Account "
                            + account.getAccountNumber()
                            + " is "
                            + account.getStatus()
            );
        }

        return account;
    }

    private void requireFunds(
            Account account,
            BigDecimal amount) {

        if (account.getBalance().compareTo(amount) < 0) {

            metrics.counter(
                    "ledger.transactions.rejected",
                    "reason",
                    "insufficient_funds"
            ).increment();

            throw LedgerException.unprocessable(
                    "Insufficient funds in "
                            + account.getAccountNumber()
            );
        }
    }

    private BigDecimal normalise(BigDecimal amount) {

        if (amount == null || amount.signum() <= 0) {
            throw LedgerException.unprocessable(
                    "Amount must be greater than zero"
            );
        }

        if (amount.stripTrailingZeros().scale() > 2) {
            throw LedgerException.unprocessable(
                    "Amount can have at most 2 decimal places"
            );
        }

        return amount.setScale(
                2,
                RoundingMode.UNNECESSARY
        );
    }

    private void post(
            LedgerTransaction tx,
            Account account,
            EntryDirection direction,
            BigDecimal amount) {

        if (direction == EntryDirection.CREDIT) {
            account.credit(amount);
        } else {
            account.debit(amount);
        }

        tx.addEntry(
                new LedgerEntry(
                        tx,
                        account,
                        direction,
                        amount,
                        account.getBalance()
                )
        );
    }

    private LedgerTransaction save(LedgerTransaction tx) {

        LedgerTransaction saved = transactions.save(tx);

        log.info(
                "{} {} {} {} (ref {})",
                saved.getType(),
                saved.getAmount(),
                saved.getCurrency(),
                "posted",
                saved.getReference()
        );

        metrics.counter(
                "ledger.transactions.posted",
                "type",
                saved.getType().name()
        ).increment();

        // CHANGE (2026-12-24): publish event to Kafka / MSK after DB save.
        // deposit, withdraw and transfer all end here, so one hook covers all three.
        String safeReference = saved.getReference().replaceAll("[\"\\\\\\r\\n]", "_");
        events.publish(
                safeReference,
                "{\"reference\":\"" + safeReference + "\","
                        + "\"type\":\"" + saved.getType().name() + "\","
                        + "\"amount\":" + saved.getAmount() + ","
                        + "\"currency\":\"" + saved.getCurrency() + "\"}"
        );

        return saved;
    }
}