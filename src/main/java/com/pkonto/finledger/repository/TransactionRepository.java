package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import com.pkonto.finledger.enums.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface TransactionRepository
        extends JpaRepository<Transaction, Long> {
    boolean existsByReversesTransferReferenceId(UUID transferReferenceId);
    Page<Transaction> findByAccountId(Long accountId, Pageable pageable);
    Page<Transaction> findByAccountIdAndType(Long accountId, TransactionType type, Pageable pageable);

    List<Transaction> findByTransferReferenceId(UUID transferReferenceId);

}