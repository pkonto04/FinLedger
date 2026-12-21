package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.ReconciliationRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReconciliationRunRepository extends JpaRepository<ReconciliationRun, Long> {

    Optional<ReconciliationRun> findByIdAndAccountId(Long id, Long accountId);

    List<ReconciliationRun> findByAccountIdOrderByCreatedAtDescIdDesc(Long accountId);
}