package com.splitledger.group;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.common.error.DuplicateResourceException;
import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.dto.AddMemberRequest;
import com.splitledger.group.dto.CreateGroupRequest;
import com.splitledger.group.dto.GroupDetailResponse;
import com.splitledger.group.dto.GroupSummaryResponse;
import com.splitledger.group.dto.MemberResponse;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

/**
 * Group use cases. Every method takes the caller's user id and enforces membership
 * itself, so authorization cannot be skipped by a controller that forgets to check.
 */
@Service
public class GroupService {

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final OutboxEventRecorder outbox;

    public GroupService(ExpenseGroupRepository groupRepository, GroupMemberRepository memberRepository,
                        UserRepository userRepository, OutboxEventRecorder outbox) {
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.outbox = outbox;
    }

    /** Creates the group and the creator's OWNER membership atomically. */
    @Transactional
    public GroupDetailResponse createGroup(UUID callerId, CreateGroupRequest request) {
        User creator = userRepository.findById(callerId)
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user no longer exists."));
        String currency = request.currency() != null ? request.currency() : creator.getDefaultCurrency();

        ExpenseGroup newGroup = new ExpenseGroup(request.name().trim(), request.description(), currency, creator);
        newGroup.setIcon(request.icon());
        ExpenseGroup group = groupRepository.save(newGroup);
        GroupMember owner = memberRepository.save(new GroupMember(group, creator, GroupRole.OWNER));
        // Flush so generated timestamps/version are populated in the response.
        memberRepository.flush();

        return GroupDetailResponse.from(group, List.of(MemberResponse.from(owner)));
    }

    /** Only an OWNER of the group may add members. */
    @Transactional
    public MemberResponse addMember(UUID callerId, UUID groupId, AddMemberRequest request) {
        ExpenseGroup group = findGroup(groupId);
        GroupMember caller = requireMembership(callerId, groupId);
        if (caller.getRole() != GroupRole.OWNER) {
            throw new ForbiddenException("Only a group owner can add members.");
        }

        User newMember = userRepository.findByEmailIgnoreCase(request.email().trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("No user is registered with that email."));
        if (memberRepository.existsByGroupIdAndUserId(groupId, newMember.getId())) {
            throw new DuplicateResourceException("That user is already a member of this group.");
        }

        GroupMember member = memberRepository.saveAndFlush(new GroupMember(group, newMember, GroupRole.MEMBER));
        MemberResponse response = MemberResponse.from(member);
        outbox.record(OutboxEventType.MEMBER_JOINED, groupId, callerId, member.getId(),
                new MemberJoinedEvent(groupId, response, MemberJoinedEvent.ADDED_BY_OWNER));
        return response;
    }

    @Transactional(readOnly = true)
    public List<GroupSummaryResponse> listGroups(UUID callerId) {
        return memberRepository.findWithGroupByUserId(callerId).stream()
                .map(GroupSummaryResponse::from)
                .toList();
    }

    /** Only members may see a group's details. */
    @Transactional(readOnly = true)
    public GroupDetailResponse getGroup(UUID callerId, UUID groupId) {
        ExpenseGroup group = findGroup(groupId);
        requireMembership(callerId, groupId);
        List<MemberResponse> members = memberRepository.findWithUserByGroupId(groupId).stream()
                .map(MemberResponse::from)
                .toList();
        return GroupDetailResponse.from(group, members);
    }

    private ExpenseGroup findGroup(UUID groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found."));
    }

    private GroupMember requireMembership(UUID userId, UUID groupId) {
        return memberRepository.findByGroupIdAndUserId(groupId, userId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this group."));
    }
}
