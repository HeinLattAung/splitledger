package com.splitledger.group.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.splitledger.group.ExpenseGroup;

public record GroupDetailResponse(UUID id, String name, String description, String currency,
                                  String icon, UUID createdBy, Instant createdAt, long version,
                                  List<MemberResponse> members) {

    public static GroupDetailResponse from(ExpenseGroup group, List<MemberResponse> members) {
        return new GroupDetailResponse(group.getId(), group.getName(), group.getDescription(),
                group.getCurrency(), group.getIcon(), group.getCreatedBy().getId(), group.getCreatedAt(),
                group.getVersion(), members);
    }
}
