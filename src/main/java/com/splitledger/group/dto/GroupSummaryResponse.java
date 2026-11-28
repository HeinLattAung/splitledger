package com.splitledger.group.dto;

import java.time.Instant;
import java.util.UUID;

import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupRole;

/** One entry of {@code GET /api/groups}; {@code role} is the caller's role in the group. */
public record GroupSummaryResponse(UUID id, String name, String description, String currency,
                                   String icon, GroupRole role, Instant createdAt) {

    public static GroupSummaryResponse from(GroupMember membership) {
        ExpenseGroup group = membership.getGroup();
        return new GroupSummaryResponse(group.getId(), group.getName(), group.getDescription(),
                group.getCurrency(), group.getIcon(), membership.getRole(), group.getCreatedAt());
    }
}
