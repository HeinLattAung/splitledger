package com.splitledger.settlement;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.group.GroupRole;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.settlement.dto.CreateSettlementRequest;
import com.splitledger.settlement.dto.SettlementResponse;
import com.splitledger.user.User;

@Service
public class SettlementService {

    private final SettlementRepository settlementRepository;
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final OutboxEventRecorder outbox;

    public SettlementService(SettlementRepository settlementRepository, ExpenseGroupRepository groupRepository,
                             GroupMemberRepository memberRepository, OutboxEventRecorder outbox) {
        this.settlementRepository = settlementRepository;
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.outbox = outbox;
    }

    /**
     * Records that payer paid payee. Any member may record it (e.g. the payee confirming
     * cash received); the caller is stored as {@code createdBy}. The settlement and its
     * SETTLEMENT_RECORDED outbox event commit together.
     */
    @Transactional
    public SettlementResponse recordSettlement(UUID callerId, UUID groupId, CreateSettlementRequest request) {
        ExpenseGroup group = findGroup(groupId);
        List<GroupMember> members = memberRepository.findWithUserByGroupId(groupId);
        User caller = findMember(members, callerId);
        if (caller == null) {
            throw new ForbiddenException("You are not a member of this group.");
        }
        if (request.payerId().equals(request.payeeId())) {
            throw new InvalidSettlementException("payerId and payeeId must be different members.");
        }
        User payer = findMember(members, request.payerId());
        if (payer == null) {
            throw new InvalidSettlementException("payerId must be a member of this group.");
        }
        User payee = findMember(members, request.payeeId());
        if (payee == null) {
            throw new InvalidSettlementException("payeeId must be a member of this group.");
        }

        Settlement settlement = new Settlement(group, payer, payee, request.amount().setScale(2),
                group.getCurrency(), request.settlementDate(),
                request.note() == null || request.note().isBlank() ? null : request.note().trim(),
                caller);
        Settlement saved = settlementRepository.saveAndFlush(settlement);
        SettlementResponse response = SettlementResponse.from(saved);
        outbox.record(OutboxEventType.SETTLEMENT_RECORDED, groupId, callerId, saved.getId(), response);
        return response;
    }

    /**
     * Undoes a recorded payment. Allowed for whoever recorded it, the payer, the payee and
     * group owners. Balances update immediately because they are computed from what remains.
     */
    @Transactional
    public void deleteSettlement(UUID callerId, UUID groupId, UUID settlementId) {
        findGroup(groupId);
        GroupMember membership = memberRepository.findByGroupIdAndUserId(groupId, callerId)
                .orElseThrow(() -> new ForbiddenException("You are not a member of this group."));
        Settlement settlement = settlementRepository.findById(settlementId)
                .filter(s -> s.getGroup().getId().equals(groupId))
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found."));

        boolean allowed = membership.getRole() == GroupRole.OWNER
                || callerId.equals(settlement.getCreatedBy().getId())
                || callerId.equals(settlement.getPayer().getId())
                || callerId.equals(settlement.getPayee().getId());
        if (!allowed) {
            throw new ForbiddenException(
                    "Only the people in this payment, whoever recorded it, or a group owner can undo it.");
        }

        SettlementResponse snapshot = SettlementResponse.from(settlement);
        settlementRepository.delete(settlement);
        settlementRepository.flush();
        outbox.record(OutboxEventType.SETTLEMENT_DELETED, groupId, callerId, settlementId, snapshot);
    }

    @Transactional(readOnly = true)
    public List<SettlementResponse> listSettlements(UUID callerId, UUID groupId) {
        findGroup(groupId);
        if (!memberRepository.existsByGroupIdAndUserId(groupId, callerId)) {
            throw new ForbiddenException("You are not a member of this group.");
        }
        return settlementRepository.findByGroupIdOrderBySettlementDateDescCreatedAtDesc(groupId).stream()
                .map(SettlementResponse::from)
                .toList();
    }

    private static User findMember(List<GroupMember> members, UUID userId) {
        return members.stream()
                .map(GroupMember::getUser)
                .filter(user -> user.getId().equals(userId))
                .findFirst()
                .orElse(null);
    }

    private ExpenseGroup findGroup(UUID groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found."));
    }
}
