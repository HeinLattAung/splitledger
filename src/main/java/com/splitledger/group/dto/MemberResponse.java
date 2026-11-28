package com.splitledger.group.dto;

import java.time.Instant;
import java.util.UUID;

import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupRole;
import com.splitledger.user.User;

public record MemberResponse(UUID userId, String email, String fullName, GroupRole role, Instant joinedAt) {

    public static MemberResponse from(GroupMember member) {
        User user = member.getUser();
        return new MemberResponse(user.getId(), user.getEmail(), user.getDisplayName(),
                member.getRole(), member.getJoinedAt());
    }
}
