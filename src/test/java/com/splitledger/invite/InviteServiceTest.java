package com.splitledger.invite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.group.GroupRole;
import com.splitledger.group.MemberJoinedEvent;
import com.splitledger.invite.dto.InviteDtos.InviteAccepted;
import com.splitledger.invite.dto.InviteDtos.InviteCreated;
import com.splitledger.invite.dto.InviteDtos.InvitePreview;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

class InviteServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");

    private final GroupInviteRepository invites = mock(GroupInviteRepository.class);
    private final ExpenseGroupRepository groups = mock(ExpenseGroupRepository.class);
    private final GroupMemberRepository members = mock(GroupMemberRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final OutboxEventRecorder outbox = mock(OutboxEventRecorder.class);
    private final InviteService service = new InviteService(invites, groups, members, users, outbox,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private User owner;
    private User newcomer;
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        owner = withId(new User("owner@example.com", "Hein", "hash", "EUR"));
        newcomer = withId(new User("mai@example.com", "Mai", "hash", "EUR"));
        group = withId(new ExpenseGroup("Lisbon trip", null, "EUR", owner));
    }

    private void givenOwner() {
        when(groups.findById(group.getId())).thenReturn(Optional.of(group));
        when(groups.existsById(group.getId())).thenReturn(true);
        when(members.findByGroupIdAndUserId(group.getId(), owner.getId()))
                .thenReturn(Optional.of(new GroupMember(group, owner, GroupRole.OWNER)));
        when(users.getReferenceById(owner.getId())).thenReturn(owner);
    }

    /** A stored invite for {@code code}, created at NOW, expiring after {@code validFor}. */
    private GroupInvite storedInvite(String code, Duration validFor) {
        GroupInvite invite = withId(new GroupInvite(group, InviteService.hash(code), owner, NOW.plus(validFor)));
        when(invites.findByCodeHash(InviteService.hash(code))).thenReturn(Optional.of(invite));
        return invite;
    }

    @Test
    void ownerCreatesALinkAndOnlyTheHashIsStored() {
        givenOwner();
        when(invites.saveAndFlush(any(GroupInvite.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        InviteCreated created = service.createInvite(owner.getId(), group.getId(), null);

        assertThat(created.code()).matches("[A-Za-z0-9_-]{32}");
        assertThat(created.joinPath()).isEqualTo("/join/" + created.code());
        assertThat(created.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(InviteService.DEFAULT_DAYS)));

        ArgumentCaptor<GroupInvite> saved = ArgumentCaptor.forClass(GroupInvite.class);
        verify(invites).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCodeHash())
                .isEqualTo(InviteService.hash(created.code()))
                .isNotEqualTo(created.code())
                .hasSize(64);
    }

    @Test
    void everyLinkGetsADifferentCode() {
        givenOwner();
        when(invites.saveAndFlush(any(GroupInvite.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        String first = service.createInvite(owner.getId(), group.getId(), 1).code();
        String second = service.createInvite(owner.getId(), group.getId(), 1).code();

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void plainMemberCannotCreateLinks() {
        when(groups.findById(group.getId())).thenReturn(Optional.of(group));
        when(members.findByGroupIdAndUserId(group.getId(), newcomer.getId()))
                .thenReturn(Optional.of(new GroupMember(group, newcomer, GroupRole.MEMBER)));

        assertThatThrownBy(() -> service.createInvite(newcomer.getId(), group.getId(), null))
                .isInstanceOf(ForbiddenException.class);
        verify(invites, never()).saveAndFlush(any());
    }

    @Test
    void previewShowsTheGroupBeforeJoining() {
        storedInvite("good-code", Duration.ofDays(7));
        when(members.countByGroupId(group.getId())).thenReturn(3L);
        when(members.existsByGroupIdAndUserId(group.getId(), newcomer.getId())).thenReturn(false);

        InvitePreview preview = service.preview(newcomer.getId(), "good-code");

        assertThat(preview.groupName()).isEqualTo("Lisbon trip");
        assertThat(preview.memberCount()).isEqualTo(3);
        assertThat(preview.invitedBy()).isEqualTo("Hein");
        assertThat(preview.alreadyMember()).isFalse();
    }

    @Test
    void acceptingJoinsAsMemberAndRecordsTheJoin() {
        storedInvite("good-code", Duration.ofDays(7));
        when(members.existsByGroupIdAndUserId(group.getId(), newcomer.getId())).thenReturn(false);
        when(users.findById(newcomer.getId())).thenReturn(Optional.of(newcomer));
        when(members.saveAndFlush(any(GroupMember.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        InviteAccepted accepted = service.accept(newcomer.getId(), "good-code");

        assertThat(accepted.alreadyMember()).isFalse();
        assertThat(accepted.groupId()).isEqualTo(group.getId());
        ArgumentCaptor<GroupMember> member = ArgumentCaptor.forClass(GroupMember.class);
        verify(members).saveAndFlush(member.capture());
        assertThat(member.getValue().getRole()).isEqualTo(GroupRole.MEMBER);
        assertThat(member.getValue().getUser()).isSameAs(newcomer);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).record(eq(OutboxEventType.MEMBER_JOINED), eq(group.getId()), eq(newcomer.getId()), any(),
                payload.capture());
        assertThat(((MemberJoinedEvent) payload.getValue()).via()).isEqualTo(MemberJoinedEvent.INVITE_LINK);
    }

    @Test
    void acceptingWhenAlreadyAMemberChangesNothing() {
        storedInvite("good-code", Duration.ofDays(7));
        when(members.existsByGroupIdAndUserId(group.getId(), owner.getId())).thenReturn(true);

        InviteAccepted accepted = service.accept(owner.getId(), "good-code");

        assertThat(accepted.alreadyMember()).isTrue();
        verify(members, never()).saveAndFlush(any());
        verifyNoInteractions(outbox);
    }

    @Test
    void expiredRevokedAndUnknownLinksAllGiveTheSame404() {
        storedInvite("expired", Duration.ofSeconds(-1));
        GroupInvite revoked = storedInvite("revoked", Duration.ofDays(7));
        revoked.revoke(NOW);
        when(invites.findByCodeHash(InviteService.hash("unknown"))).thenReturn(Optional.empty());

        for (String code : new String[] {"expired", "revoked", "unknown", "", "x".repeat(200)}) {
            assertThatThrownBy(() -> service.accept(newcomer.getId(), code))
                    .as(code)
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage(InviteService.INVALID_LINK);
        }
        verify(members, never()).saveAndFlush(any());
    }

    @Test
    void ownerRevokesALink() {
        givenOwner();
        GroupInvite invite = storedInvite("to-revoke", Duration.ofDays(7));
        when(invites.findById(invite.getId())).thenReturn(Optional.of(invite));

        service.revokeInvite(owner.getId(), group.getId(), invite.getId());

        assertThat(invite.getRevokedAt()).isEqualTo(NOW);
        assertThat(invite.isUsableAt(NOW)).isFalse();
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
