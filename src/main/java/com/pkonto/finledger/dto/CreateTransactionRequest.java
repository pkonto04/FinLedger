package com.pkonto.finledger.dto;

import com.pkonto.finledger.enums.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public class CreateTransactionRequest {
        @NotNull
        @DecimalMin(value="0.01")
        private BigDecimal amount;

        @NotNull
        private TransactionType type;

        public BigDecimal getAmount(){
            return amount;
        }
        public void setAmount(BigDecimal amount){
            this.amount=amount;
        }
        public void setType(TransactionType type){
            this.type=type;
        }
        public TransactionType getType(){
            return type;
        }
}
