package com.splitledger.outbox;

public enum OutboxStatus {
    /** Waiting to be dispatched (including events that failed but have retries left). */
    PENDING,
    /** Dispatched successfully. */
    PROCESSED,
    /** Gave up after the maximum number of attempts; needs a human to look at last_error. */
    FAILED
}
