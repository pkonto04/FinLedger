package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;

//Account is the object type repo stores
//Long is the data type of  Account's primary key
public interface AccountRepository extends  JpaRepository<Account, Long>{

}
