package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.InvestmentValuation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface InvestmentValuationRepository extends JpaRepository<InvestmentValuation, Long> {

    List<InvestmentValuation> findByInvestmentIdOrderByValuationDateAsc(Long investmentId);

    boolean existsByInvestmentIdAndValuationDate(Long investmentId, LocalDate valuationDate);
}