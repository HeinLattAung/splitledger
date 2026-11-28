package com.splitledger.outbox;

/** Each event type and the aggregate it belongs to. */
public enum OutboxEventType {
    EXPENSE_CREATED("EXPENSE"),
    EXPENSE_UPDATED("EXPENSE"),
    EXPENSE_DELETED("EXPENSE"),
    SETTLEMENT_RECORDED("SETTLEMENT"),
    SETTLEMENT_DELETED("SETTLEMENT"),
    MEMBER_JOINED("GROUP_MEMBER");

    private final String aggregateType;

    OutboxEventType(String aggregateType) {
        this.aggregateType = aggregateType;
    }

    public String aggregateType() {
        return aggregateType;
    }
}
