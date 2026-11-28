package com.splitledger.invite.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Request and response shapes for invite links. */
public final class InviteDtos {

    private InviteDtos() {
    }

    /** @param expiresInDays 1–30, default 7 */
    public record CreateInviteRequest(@Min(1) @Max(30) Integer expiresInDays) {
    }

    /**
     * Returned once, when the link is created; the code cannot be looked up again.
     *
     * @param joinPath the path the frontend serves for this link, e.g. {@code /join/<code>}
     */
    public record InviteCreated(UUID id, UUID groupId, String code, String joinPath, Instant expiresAt) {
    }

    /** What someone sees before accepting a link. */
    public record InvitePreview(UUID groupId, String groupName, long memberCount, String invitedBy,
                                Instant expiresAt, boolean alreadyMember) {
    }

    /** @param alreadyMember true if they were in the group before; accepting is then a no-op */
    public record InviteAccepted(UUID groupId, String groupName, boolean alreadyMember) {
    }
}
