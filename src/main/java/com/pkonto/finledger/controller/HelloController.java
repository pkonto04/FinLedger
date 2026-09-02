package com.pkonto.finledger.controller;

import java.math.BigDecimal;
import com.pkonto.finledger.dto.AccountResponse;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;

@RestController
public class HelloController {
    @GetMapping ("/api/hello")

public String hello(){
    return "FinLedger is running";
    }

    @GetMapping("/api/account")
    public AccountResponse getAccount(){
           return new AccountResponse(
                   1L,                          //id
                   "demo user",                 //owner
                   new BigDecimal("2500.00"),   //balance
                   "EUR"                        //currency
           );
    }
}
