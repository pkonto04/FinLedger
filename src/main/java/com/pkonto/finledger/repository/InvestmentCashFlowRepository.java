package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.InvestmentCashFlow;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InvestmentCashFlowRepository extends JpaRepository<InvestmentCashFlow, Long> {

    List<InvestmentCashFlow> findByInvestmentIdOrderByFlowDateAscIdAsc(Long investmentId);
}