package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.FundInvestment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FundInvestmentRepository extends JpaRepository<FundInvestment, Long> {

    List<FundInvestment> findByUserIdOrderByIdAsc(Long userId);

    Optional<FundInvestment> findByIdAndUserId(Long id, Long userId);
}