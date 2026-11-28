package com.splitledger.expense;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.expense.dto.CreateExpenseRequest;
import com.splitledger.expense.dto.ExactSplitRequest;
import com.splitledger.expense.dto.ExpenseResponse;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;

/**
 * Expense use cases. Like {@code GroupService}, every method takes the caller's id and
 * checks group membership itself.
 */
@Service
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final OutboxEventRecorder outbox;

    public ExpenseService(ExpenseRepository expenseRepository, ExpenseGroupRepository groupRepository,
                          GroupMemberRepository memberRepository, OutboxEventRecorder outbox) {
        this.expenseRepository = expenseRepository;
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.outbox = outbox;
    }

    /**
     * Saves the expense, all of its splits and an EXPENSE_CREATED outbox event in one
     * transaction: all rows or none.
     */
    @Transactional
    public ExpenseResponse createExpense(UUID callerId, UUID groupId, CreateExpenseRequest request) {
        ExpenseGroup group = findGroup(groupId);
        Map<UUID, User> members = membersById(groupId);
        User caller = members.get(callerId);
        if (caller == null) {
            throw new ForbiddenException("You are not a member of this group.");
        }
        User payer = members.get(request.paidByUserId());
        if (payer == null) {
            throw new InvalidExpenseException("paidByUserId must be a member of this group.");
        }

        Map<User, BigDecimal> shares = switch (request.splitType()) {
            case EQUAL -> equalShares(request, members, payer);
            case EXACT -> exactShares(request, members);
        };

        Expense expense = new Expense(group, payer, caller, request.description().trim(),
                request.totalAmount().setScale(SplitCalculator.SCALE), group.getCurrency(),
                request.expenseDate());
        shares.forEach(expense::addSplit);
        // Flush inside the transaction so any constraint violation rolls back expense and splits together.
        Expense saved = expenseRepository.saveAndFlush(expense);
        ExpenseResponse response = ExpenseResponse.from(saved);
        outbox.record(OutboxEventType.EXPENSE_CREATED, saved.getId(), response);
        return response;
    }

    @Transactional(readOnly = true)
    public List<ExpenseResponse> listExpenses(UUID callerId, UUID groupId) {
        findGroup(groupId);
        if (!memberRepository.existsByGroupIdAndUserId(groupId, callerId)) {
            throw new ForbiddenException("You are not a member of this group.");
        }
        return expenseRepository.findByGroupIdOrderByExpenseDateDescCreatedAtDesc(groupId).stream()
                .map(ExpenseResponse::from)
                .toList();
    }

    private Map<User, BigDecimal> equalShares(CreateExpenseRequest request, Map<UUID, User> members, User payer) {
        if (request.splits() != null && !request.splits().isEmpty()) {
            throw new InvalidExpenseException("splits is only used with EXACT; use participantUserIds for EQUAL.");
        }
        List<User> participants = request.participantUserIds() == null || request.participantUserIds().isEmpty()
                ? new ArrayList<>(members.values())
                : resolveParticipants(request.participantUserIds(), members);

        // Leftover cents go to index 0 first, so put the payer there when they share the cost.
        if (participants.remove(payer)) {
            participants.addFirst(payer);
        }

        List<BigDecimal> amounts = SplitCalculator.equal(request.totalAmount(), participants.size());
        Map<User, BigDecimal> shares = new LinkedHashMap<>();
        for (int i = 0; i < participants.size(); i++) {
            shares.put(participants.get(i), amounts.get(i));
        }
        return shares;
    }

    private Map<User, BigDecimal> exactShares(CreateExpenseRequest request, Map<UUID, User> members) {
        if (request.participantUserIds() != null && !request.participantUserIds().isEmpty()) {
            throw new InvalidExpenseException("participantUserIds is only used with EQUAL; use splits for EXACT.");
        }
        List<ExactSplitRequest> splits = request.splits() == null ? List.of() : request.splits();
        List<User> participants = resolveParticipants(splits.stream().map(ExactSplitRequest::userId).toList(), members);
        List<BigDecimal> amounts = SplitCalculator.exact(request.totalAmount(),
                splits.stream().map(ExactSplitRequest::amount).toList());

        Map<User, BigDecimal> shares = new LinkedHashMap<>();
        for (int i = 0; i < participants.size(); i++) {
            shares.put(participants.get(i), amounts.get(i));
        }
        return shares;
    }

    /** Maps ids to members in the given order, rejecting duplicates and non-members. */
    private static List<User> resolveParticipants(List<UUID> userIds, Map<UUID, User> members) {
        Set<UUID> seen = new HashSet<>();
        List<User> participants = new ArrayList<>(userIds.size());
        for (UUID userId : userIds) {
            if (!seen.add(userId)) {
                throw new InvalidExpenseException("User " + userId + " appears more than once in the split.");
            }
            User user = members.get(userId);
            if (user == null) {
                throw new InvalidExpenseException("User " + userId + " is not a member of this group.");
            }
            participants.add(user);
        }
        return participants;
    }

    /** Group members keyed by user id, in join order (so the default EQUAL order is deterministic). */
    private Map<UUID, User> membersById(UUID groupId) {
        Map<UUID, User> members = new LinkedHashMap<>();
        for (GroupMember member : memberRepository.findWithUserByGroupId(groupId)) {
            members.put(member.getUser().getId(), member.getUser());
        }
        return members;
    }

    private ExpenseGroup findGroup(UUID groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found."));
    }
}
