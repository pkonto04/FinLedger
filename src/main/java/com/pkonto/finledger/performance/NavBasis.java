package com.pkonto.finledger.performance;

/** Where the NAV used in the metrics came from. */
public enum NavBasis {
    VALUATION,        // a valuation exactly as reported, with no cash flows since
    ROLLED_FORWARD,   // last valuation adjusted for contributions/distributions since
    COST              // no valuation yet: paid-in minus distributed, as an estimate
}