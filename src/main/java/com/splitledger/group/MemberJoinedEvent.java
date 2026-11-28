package com.splitledger.group;

import java.util.UUID;

import com.splitledger.group.dto.MemberResponse;

/**
 * Payload of a MEMBER_JOINED outbox event.
 *
 * @param via how they joined: {@link #ADDED_BY_OWNER} or {@link #INVITE_LINK}
 */
public record MemberJoinedEvent(UUID groupId, MemberResponse member, String via) {

    public static final String ADDED_BY_OWNER = "ADDED_BY_OWNER";
    public static final String INVITE_LINK = "INVITE_LINK";
}
