package com.pkonto.finledger.fees;

/** What cash the waterfall is run on. */
public enum WaterfallBasis {
    REALISED,                  // distributions actually paid: carry earned so far
    HYPOTHETICAL_LIQUIDATION   // distributions + current NAV, as if everything were sold today: accrued carry
}