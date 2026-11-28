package com.splitledger.expense;

public enum SplitType {
    /** Total divided evenly; leftover cents go to the payer first, then in participant order. */
    EQUAL,
    /** Caller gives each participant's amount; they must add up to the total. */
    EXACT
}
