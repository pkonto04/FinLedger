package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.InvestmentFeeTerms;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvestmentFeeTermsRepository extends JpaRepository<InvestmentFeeTerms, Long> {
}