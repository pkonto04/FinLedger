package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

import java.util.List;

public interface TransactionRepository
        extends JpaRepository<Transaction, Long> {
    boolean existsByReversesTransferReferenceId(UUID transferReferenceId);
    List<Transaction> findByAccountIdOrderByCreatedAtDesc(Long accountId);
    List<Transaction> findByTransferReferenceId(UUID transferReferenceId);

}