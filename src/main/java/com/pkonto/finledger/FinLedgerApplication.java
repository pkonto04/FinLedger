package com.pkonto.finledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FinLedgerApplication {

	public static void main(String[] args) {
		SpringApplication.run(FinLedgerApplication.class, args);
	}

}
