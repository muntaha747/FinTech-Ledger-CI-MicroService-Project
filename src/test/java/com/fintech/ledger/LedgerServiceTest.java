package com.fintech.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fintech.ledger.account.Account;
import com.fintech.ledger.error.LedgerException;
import com.fintech.ledger.transaction.LedgerService;
import com.fintech.ledger.transaction.LedgerTransaction;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

@SpringBootTest
class LedgerServiceTest {

    @Autowired
    LedgerService ledger;

    private String ref() {
        return java.util.UUID.randomUUID().toString();
    }

    @Test
    void depositIncreasesBalance() {
        Account acc = ledger.openAccount("Alice", "cad");
        ledger.deposit(ref(), acc.getAccountNumber(), new BigDecimal("100.50"), "salary");

        assertThat(ledger.getAccount(acc.getAccountNumber()).getBalance()).isEqualByComparingTo("100.50");
        assertThat(acc.getCurrency()).isEqualTo("CAD");
    }

    @Test
    void transferMovesMoneyAndKeepsBooksBalanced() {
        Account a = ledger.openAccount("Alice", "CAD");
        Account b = ledger.openAccount("Bob", "CAD");
        ledger.deposit(ref(), a.getAccountNumber(), new BigDecimal("200"), null);

        LedgerTransaction tx = ledger.transfer(ref(), a.getAccountNumber(), b.getAccountNumber(),
                new BigDecimal("75.25"), "rent");

        assertThat(ledger.getAccount(a.getAccountNumber()).getBalance()).isEqualByComparingTo("124.75");
        assertThat(ledger.getAccount(b.getAccountNumber()).getBalance()).isEqualByComparingTo("75.25");
        assertThat(tx.getEntries()).hasSize(2);
        assertThat(ledger.history(a.getAccountNumber(), PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2);
    }

    @Test
    void sameReferenceIsOnlyChargedOnce() {
        Account acc = ledger.openAccount("Alice", "CAD");
        String reference = ref();

        LedgerTransaction first = ledger.deposit(reference, acc.getAccountNumber(), new BigDecimal("50"), null);
        LedgerTransaction retry = ledger.deposit(reference, acc.getAccountNumber(), new BigDecimal("50"), null);

        assertThat(retry.getId()).isEqualTo(first.getId());
        assertThat(ledger.getAccount(acc.getAccountNumber()).getBalance()).isEqualByComparingTo("50");
    }

    @Test
    void cannotOverdraw() {
        Account acc = ledger.openAccount("Alice", "CAD");
        ledger.deposit(ref(), acc.getAccountNumber(), new BigDecimal("10"), null);

        assertThatThrownBy(() -> ledger.withdraw(ref(), acc.getAccountNumber(), new BigDecimal("10.01"), null))
                .isInstanceOf(LedgerException.class)
                .hasMessageContaining("Insufficient funds");
        assertThat(ledger.getAccount(acc.getAccountNumber()).getBalance()).isEqualByComparingTo("10");
    }

    @Test
    void rejectsBadAmountsCurrencyMismatchAndFrozenAccounts() {
        Account cad = ledger.openAccount("Alice", "CAD");
        Account usd = ledger.openAccount("Bob", "USD");
        ledger.deposit(ref(), cad.getAccountNumber(), new BigDecimal("100"), null);

        assertThatThrownBy(() -> ledger.deposit(ref(), cad.getAccountNumber(), new BigDecimal("1.001"), null))
                .hasMessageContaining("2 decimal places");
        assertThatThrownBy(() -> ledger.transfer(ref(), cad.getAccountNumber(), usd.getAccountNumber(),
                BigDecimal.ONE, null)).hasMessageContaining("Currency mismatch");

        ledger.freezeAccount(cad.getAccountNumber());
        assertThatThrownBy(() -> ledger.withdraw(ref(), cad.getAccountNumber(), BigDecimal.ONE, null))
                .hasMessageContaining("FROZEN");
    }

    @Test
    void parallelWithdrawalsNeverOverspend() throws Exception {
        Account acc = ledger.openAccount("Alice", "CAD");
        ledger.deposit(ref(), acc.getAccountNumber(), new BigDecimal("100"), null);

        // 20 requests of $10 at the same time against $100: exactly 10 must succeed.
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicInteger ok = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            futures.add(pool.submit(() -> {
                try {
                    ledger.withdraw(ref(), acc.getAccountNumber(), BigDecimal.TEN, null);
                    ok.incrementAndGet();
                } catch (LedgerException ignored) {
                    // insufficient funds - expected for the extra requests
                }
            }));
        }
        for (Future<?> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(ok.get()).isEqualTo(10);
        assertThat(ledger.getAccount(acc.getAccountNumber()).getBalance()).isEqualByComparingTo("0");
    }
}
