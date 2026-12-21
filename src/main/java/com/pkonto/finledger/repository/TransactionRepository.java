package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Page<Transaction> findByAccountId(Long accountId, Pageable pageable);

    Page<Transaction> findByAccountIdAndType(Long accountId, TransactionType type, Pageable pageable);

    List<Transaction> findByTransferReferenceId(UUID transferReferenceId);

    boolean existsByReversesTransferReferenceId(UUID transferReferenceId);

    // [from, to): includes 'from', excludes 'to', so whole days can be expressed exactly
    @Query("""
            select t from Transaction t
             where t.account.id = :accountId
               and t.createdAt >= :from
               and t.createdAt < :to
             order by t.createdAt, t.id
            """)
    List<Transaction> findForPeriod(Long accountId, LocalDateTime from, LocalDateTime to);
}