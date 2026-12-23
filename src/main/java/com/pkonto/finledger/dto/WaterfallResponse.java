package com.pkonto.finledger.dto;

import com.pkonto.finledger.fees.WaterfallBasis;
import com.pkonto.finledger.fees.WaterfallResult;
import com.pkonto.finledger.fees.WaterfallTier;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** nav is the value added to distributions for a hypothetical liquidation; null for REALISED. */
public record WaterfallResponse(
        Long investmentId,
        String currency,
        LocalDate asOf,
        WaterfallBasis basis,
        BigDecimal distributed,
        BigDecimal nav,
        BigDecimal distributable,
        BigDecimal paidIn,
        BigDecimal preferredReturn,
        List<WaterfallTier> tiers,
        BigDecimal lpTotal,
        BigDecimal gpCarry,
        BigDecimal profit,
        BigDecimal effectiveCarryRate
) {
    public static WaterfallResponse from(Long investmentId, String currency, WaterfallBasis basis,
                                         BigDecimal distributed, BigDecimal nav, WaterfallResult r) {
        return new WaterfallResponse(
                investmentId, currency, r.asOf(), basis, distributed, nav,
                r.distributable(), r.paidIn(), r.preferredReturn(), r.tiers(),
                r.lpTotal(), r.gpCarry(), r.profit(), r.effectiveCarryRate());
    }
}