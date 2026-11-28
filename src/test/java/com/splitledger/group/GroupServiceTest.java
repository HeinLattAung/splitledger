package com.splitledger.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.common.error.DuplicateResourceException;
import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.dto.AddMemberRequest;
import com.splitledger.group.dto.CreateGroupRequest;
import com.splitledger.group.dto.GroupDetailResponse;
import com.splitledger.group.dto.MemberResponse;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class GroupServiceTest {

    @Mock
    private ExpenseGroupRepository groupRepository;
    @Mock
    private GroupMemberRepository memberRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private OutboxEventRecorder outbox;
    @InjectMocks
    private GroupService groupService;

    private User owner;
    private User bob;
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        owner = withId(new User("owner@example.com", "Owner", "hash", "EUR"));
        bob = withId(new User("bob@example.com", "Bob", "hash", "USD"));
        group = withId(new ExpenseGroup("Trip", null, "EUR", owner));
    }

    @Test
    void createGroupAddsCreatorAsOwnerAndDefaultsCurrency() {
        when(userRepository.findById(owner.getId())).thenReturn(Optional.of(owner));
        when(groupRepository.save(any(ExpenseGroup.class))).thenAnswer(inv -> withId(inv.getArgument(0)));
        when(memberRepository.save(any(GroupMember.class))).thenAnswer(inv -> inv.getArgument(0));

        GroupDetailResponse response = groupService.createGroup(owner.getId(), new CreateGroupRequest("Trip", null, null));

        ArgumentCaptor<GroupMember> membership = ArgumentCaptor.forClass(GroupMember.class);
        verify(memberRepository).save(membership.capture());
        assertThat(membership.getValue().getUser()).isSameAs(owner);
        assertThat(membership.getValue().getRole()).isEqualTo(GroupRole.OWNER);
        assertThat(response.currency()).isEqualTo("EUR");
        assertThat(response.members()).extracting(MemberResponse::role).containsExactly(GroupRole.OWNER);
        assertThat(response.icon()).isNull();
    }

    @Test
    void createGroupKeepsTheChosenIcon() {
        when(userRepository.findById(owner.getId())).thenReturn(Optional.of(owner));
        when(groupRepository.save(any(ExpenseGroup.class))).thenAnswer(inv -> withId(inv.getArgument(0)));
        when(memberRepository.save(any(GroupMember.class))).thenAnswer(inv -> inv.getArgument(0));

        GroupDetailResponse response =
                groupService.createGroup(owner.getId(), new CreateGroupRequest("Flat 4B", null, null, "home"));

        assertThat(response.icon()).isEqualTo("home");
    }

    @Test
    void ownerCanAddExistingUserAsMember() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), owner.getId()))
                .thenReturn(Optional.of(new GroupMember(group, owner, GroupRole.OWNER)));
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(bob));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), bob.getId())).thenReturn(false);
        when(memberRepository.saveAndFlush(any(GroupMember.class))).thenAnswer(inv -> inv.getArgument(0));

        MemberResponse added = groupService.addMember(owner.getId(), group.getId(), new AddMemberRequest("Bob@Example.com"));

        assertThat(added.userId()).isEqualTo(bob.getId());
        assertThat(added.role()).isEqualTo(GroupRole.MEMBER);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).record(eq(OutboxEventType.MEMBER_JOINED), eq(group.getId()), eq(owner.getId()), any(),
                payload.capture());
        assertThat(payload.getValue()).isEqualTo(new MemberJoinedEvent(group.getId(), added,
                MemberJoinedEvent.ADDED_BY_OWNER));
    }

    @Test
    void plainMemberCannotAddMembers() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), bob.getId()))
                .thenReturn(Optional.of(new GroupMember(group, bob, GroupRole.MEMBER)));

        assertThatThrownBy(() -> groupService.addMember(bob.getId(), group.getId(), new AddMemberRequest("x@example.com")))
                .isInstanceOf(ForbiddenException.class);
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void nonMemberCannotAddMembers() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), bob.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> groupService.addMember(bob.getId(), group.getId(), new AddMemberRequest("x@example.com")))
                .isInstanceOf(ForbiddenException.class);
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void addingExistingMemberIsConflict() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), owner.getId()))
                .thenReturn(Optional.of(new GroupMember(group, owner, GroupRole.OWNER)));
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(bob));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), bob.getId())).thenReturn(true);

        assertThatThrownBy(() -> groupService.addMember(owner.getId(), group.getId(), new AddMemberRequest("bob@example.com")))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void addingUnknownEmailIsNotFound() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), owner.getId()))
                .thenReturn(Optional.of(new GroupMember(group, owner, GroupRole.OWNER)));
        when(userRepository.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> groupService.addMember(owner.getId(), group.getId(), new AddMemberRequest("ghost@example.com")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void memberCanReadGroupDetails() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), bob.getId()))
                .thenReturn(Optional.of(new GroupMember(group, bob, GroupRole.MEMBER)));
        when(memberRepository.findWithUserByGroupId(group.getId())).thenReturn(List.of(
                new GroupMember(group, owner, GroupRole.OWNER), new GroupMember(group, bob, GroupRole.MEMBER)));

        GroupDetailResponse details = groupService.getGroup(bob.getId(), group.getId());

        assertThat(details.members()).hasSize(2);
        assertThat(details.createdBy()).isEqualTo(owner.getId());
    }

    @Test
    void nonMemberCannotReadGroupDetails() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), bob.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> groupService.getGroup(bob.getId(), group.getId()))
                .isInstanceOf(ForbiddenException.class);
        verify(memberRepository, never()).findWithUserByGroupId(any());
    }

    @Test
    void unknownGroupIsNotFound() {
        UUID missing = UUID.randomUUID();
        when(groupRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> groupService.getGroup(owner.getId(), missing))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
