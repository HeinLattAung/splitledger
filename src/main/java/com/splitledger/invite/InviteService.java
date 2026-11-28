package com.splitledger.invite;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.group.GroupRole;
import com.splitledger.group.MemberJoinedEvent;
import com.splitledger.group.dto.MemberResponse;
import com.splitledger.invite.dto.InviteDtos.InviteAccepted;
import com.splitledger.invite.dto.InviteDtos.InviteCreated;
import com.splitledger.invite.dto.InviteDtos.InvitePreview;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

/**
 * Invite links. A link is a random code; only its SHA-256 hash is stored, and the code is
 * shown once when the link is made. Unknown, expired and revoked codes all get the same 404
 * so the API never reveals which codes once existed.
 */
@Service
public class InviteService {

    static final int DEFAULT_DAYS = 7;
    static final String INVALID_LINK = "This invite link is invalid or has expired.";
    private static final int CODE_BYTES = 24; // 192 bits -> 32 URL-safe characters

    private final GroupInviteRepository invites;
    private final ExpenseGroupRepository groups;
    private final GroupMemberRepository members;
    private final UserRepository users;
    private final OutboxEventRecorder outbox;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public InviteService(GroupInviteRepository invites, ExpenseGroupRepository groups, GroupMemberRepository members,
                         UserRepository users, OutboxEventRecorder outbox) {
        this(invites, groups, members, users, outbox, Clock.systemUTC());
    }

    InviteService(GroupInviteRepository invites, ExpenseGroupRepository groups, GroupMemberRepository members,
                  UserRepository users, OutboxEventRecorder outbox, Clock clock) {
        this.invites = invites;
        this.groups = groups;
        this.members = members;
        this.users = users;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Owners only. Returns the code; this is the only time it is available. */
    @Transactional
    public InviteCreated createInvite(UUID callerId, UUID groupId, Integer expiresInDays) {
        ExpenseGroup group = groups.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found."));
        requireOwner(callerId, groupId);
        User creator = users.getReferenceById(callerId);

        String code = newCode();
        Instant expiresAt = clock.instant().plus(Duration.ofDays(expiresInDays == null ? DEFAULT_DAYS : expiresInDays));
        GroupInvite invite = invites.saveAndFlush(new GroupInvite(group, hash(code), creator, expiresAt));
        return new InviteCreated(invite.getId(), groupId, code, "/join/" + code, expiresAt);
    }

    /** Owners only. Revoking twice is fine. */
    @Transactional
    public void revokeInvite(UUID callerId, UUID groupId, UUID inviteId) {
        if (!groups.existsById(groupId)) {
            throw new ResourceNotFoundException("Group not found.");
        }
        requireOwner(callerId, groupId);
        GroupInvite invite = invites.findById(inviteId)
                .filter(i -> i.getGroup().getId().equals(groupId))
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found."));
        invite.revoke(clock.instant());
    }

    @Transactional(readOnly = true)
    public InvitePreview preview(UUID callerId, String code) {
        GroupInvite invite = findUsable(code);
        ExpenseGroup group = invite.getGroup();
        return new InvitePreview(group.getId(), group.getName(), members.countByGroupId(group.getId()),
                invite.getCreatedBy().getDisplayName(), invite.getExpiresAt(),
                members.existsByGroupIdAndUserId(group.getId(), callerId));
    }

    /** Joins the caller as a MEMBER. Accepting a link for a group you're already in changes nothing. */
    @Transactional
    public InviteAccepted accept(UUID callerId, String code) {
        GroupInvite invite = findUsable(code);
        ExpenseGroup group = invite.getGroup();
        if (members.existsByGroupIdAndUserId(group.getId(), callerId)) {
            return new InviteAccepted(group.getId(), group.getName(), true);
        }
        User user = users.findById(callerId)
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user no longer exists."));
        GroupMember member = members.saveAndFlush(new GroupMember(group, user, GroupRole.MEMBER));
        outbox.record(OutboxEventType.MEMBER_JOINED, group.getId(), callerId, member.getId(),
                new MemberJoinedEvent(group.getId(), MemberResponse.from(member), MemberJoinedEvent.INVITE_LINK));
        return new InviteAccepted(group.getId(), group.getName(), false);
    }

    private GroupInvite findUsable(String code) {
        if (code == null || code.isBlank() || code.length() > 128) {
            throw new ResourceNotFoundException(INVALID_LINK);
        }
        return invites.findByCodeHash(hash(code))
                .filter(i -> i.isUsableAt(clock.instant()))
                .orElseThrow(() -> new ResourceNotFoundException(INVALID_LINK));
    }

    private void requireOwner(UUID callerId, UUID groupId) {
        GroupMember membership = members.findByGroupIdAndUserId(groupId, callerId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this group."));
        if (membership.getRole() != GroupRole.OWNER) {
            throw new ForbiddenException("Only a group owner can manage invite links.");
        }
    }

    private String newCode() {
        byte[] bytes = new byte[CODE_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
