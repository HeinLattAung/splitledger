package com.splitledger.outbox;

/** Each event type and the aggregate it belongs to. */
public enum OutboxEventType {
    EXPENSE_CREATED("EXPENSE"),
    SETTLEMENT_RECORDED("SETTLEMENT");

    private final String aggregateType;

    OutboxEventType(String aggregateType) {
        this.aggregateType = aggregateType;
    }

    public String aggregateType() {
        return aggregateType;
    }
}
