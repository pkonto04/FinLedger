package com.pkonto.finledger.fees;

import java.math.BigDecimal;

public record WaterfallTier(WaterfallTierType tier, BigDecimal lpAmount, BigDecimal gpAmount) {

    public BigDecimal total() {
        return lpAmount.add(gpAmount);
    }
}