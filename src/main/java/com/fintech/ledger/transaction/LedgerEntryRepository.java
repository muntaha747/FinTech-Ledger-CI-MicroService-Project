package com.fintech.ledger.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    @EntityGraph(attributePaths = {"account", "transaction"})
    Page<LedgerEntry> findByAccountAccountNumberOrderByIdDesc(String accountNumber, Pageable pageable);
}
