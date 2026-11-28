package com.splitledger.activity.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * One page of a group's activity, newest first.
 *
 * @param items      the events on this page
 * @param nextBefore pass as {@code before} to get the next (older) page; null when there is none
 */
public record ActivityPage(List<Item> items, UUID nextBefore) {

    /**
     * @param type       e.g. EXPENSE_CREATED, EXPENSE_UPDATED, EXPENSE_DELETED, SETTLEMENT_RECORDED,
     *                   SETTLEMENT_DELETED, MEMBER_JOINED
     * @param actor      who did it (null for events recorded before activity tracking existed)
     * @param data       the event's details: the expense, settlement or member as the API returns it
     */
    public record Item(UUID id, String type, Actor actor, Instant occurredAt, JsonNode data) {
    }

    public record Actor(UUID userId, String fullName) {
    }
}
