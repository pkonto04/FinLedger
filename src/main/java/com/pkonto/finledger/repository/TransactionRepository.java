package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionRepository extends JpaRepository<Transaction,Long>{

}
