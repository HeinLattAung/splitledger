package com.splitledger.expense;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.expense.dto.CreateExpenseRequest;
import com.splitledger.expense.dto.ExactSplitRequest;
import com.splitledger.expense.dto.ExpenseResponse;
import com.splitledger.expense.dto.UpdateExpenseRequest;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.group.GroupRole;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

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
    private final EntityManager entityManager;

    public ExpenseService(ExpenseRepository expenseRepository, ExpenseGroupRepository groupRepository,
                          GroupMemberRepository memberRepository, OutboxEventRecorder outbox,
                          EntityManager entityManager) {
        this.expenseRepository = expenseRepository;
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.outbox = outbox;
        this.entityManager = entityManager;
    }

    /** What both creating and editing need to compute an expense's splits. */
    private record ExpenseInput(String description, BigDecimal totalAmount, LocalDate expenseDate,
                                UUID paidByUserId, SplitType splitType,
                                List<UUID> participantUserIds, List<ExactSplitRequest> splits) {

        static ExpenseInput of(CreateExpenseRequest r) {
            return new ExpenseInput(r.description(), r.totalAmount(), r.expenseDate(), r.paidByUserId(),
                    r.splitType(), r.participantUserIds(), r.splits());
        }

        static ExpenseInput of(UpdateExpenseRequest r) {
            return new ExpenseInput(r.description(), r.totalAmount(), r.expenseDate(), r.paidByUserId(),
                    r.splitType(), r.participantUserIds(), r.splits());
        }
    }

    /** An edit as stored in the outbox / activity feed: what it looked like before and after. */
    public record ExpenseChange(ExpenseResponse before, ExpenseResponse after) {
    }

    /**
     * Saves the expense, all of its splits and an EXPENSE_CREATED outbox event in one
     * transaction: all rows or none.
     */
    @Transactional
    public ExpenseResponse createExpense(UUID callerId, UUID groupId, CreateExpenseRequest request) {
        ExpenseGroup group = findGroup(groupId);
        Map<UUID, User> members = membersById(groupId);
        User caller = requireMember(members, callerId);
        ExpenseInput input = ExpenseInput.of(request);
        User payer = requirePayer(members, input);
        Map<User, BigDecimal> shares = computeShares(input, members, payer);

        Expense expense = new Expense(group, payer, caller, input.description().trim(),
                input.totalAmount().setScale(SplitCalculator.SCALE), group.getCurrency(),
                input.expenseDate());
        shares.forEach(expense::addSplit);
        // Flush inside the transaction so any constraint violation rolls back expense and splits together.
        Expense saved = expenseRepository.saveAndFlush(expense);
        ExpenseResponse response = ExpenseResponse.from(saved);
        outbox.record(OutboxEventType.EXPENSE_CREATED, groupId, callerId, saved.getId(), response);
        return response;
    }

    /**
     * Replaces an expense's details and splits. Allowed for whoever added it, whoever paid,
     * and group owners. The client sends the version it last saw; if the expense changed since,
     * this fails with 409 rather than silently overwriting someone else's edit.
     */
    @Transactional
    public ExpenseResponse updateExpense(UUID callerId, UUID groupId, UUID expenseId, UpdateExpenseRequest request) {
        findGroup(groupId);
        Map<UUID, User> members = membersById(groupId);
        requireMember(members, callerId);
        Expense expense = findExpense(groupId, expenseId);
        requireCanChange(callerId, groupId, expense);
        if (expense.getVersion() != request.version()) {
            throw new ObjectOptimisticLockingFailureException(Expense.class, expenseId);
        }
        // Lock the row and bump its version right away (also covers edits that only change splits,
        // which live in another table). A concurrent edit waits here, then fails its version check.
        try {
            entityManager.lock(expense, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        } catch (jakarta.persistence.OptimisticLockException e) {
            // Another edit committed while we waited for the lock. Direct EntityManager calls are
            // not translated by Spring, so convert it here to the same 409 as a stale version.
            throw new ObjectOptimisticLockingFailureException(Expense.class, expenseId, e);
        }

        ExpenseInput input = ExpenseInput.of(request);
        User payer = requirePayer(members, input);
        Map<User, BigDecimal> shares = computeShares(input, members, payer);
        ExpenseResponse before = ExpenseResponse.from(expense);

        expense.setDescription(input.description().trim());
        expense.setAmount(input.totalAmount().setScale(SplitCalculator.SCALE));
        expense.setExpenseDate(input.expenseDate());
        expense.setPaidBy(payer);
        expense.clearSplits();
        // Delete the old splits before inserting new ones: Hibernate otherwise inserts first and
        // trips the one-split-per-user unique constraint when the same person stays in the split.
        expenseRepository.flush();
        shares.forEach(expense::addSplit);
        Expense saved = expenseRepository.saveAndFlush(expense);

        ExpenseResponse after = ExpenseResponse.from(saved);
        outbox.record(OutboxEventType.EXPENSE_UPDATED, groupId, callerId, expenseId, new ExpenseChange(before, after));
        return after;
    }

    /** Deletes an expense and its splits. Same permission rule as editing. */
    @Transactional
    public void deleteExpense(UUID callerId, UUID groupId, UUID expenseId) {
        findGroup(groupId);
        if (!memberRepository.existsByGroupIdAndUserId(groupId, callerId)) {
            throw new ForbiddenException("You are not a member of this group.");
        }
        Expense expense = findExpense(groupId, expenseId);
        requireCanChange(callerId, groupId, expense);

        ExpenseResponse snapshot = ExpenseResponse.from(expense);
        expenseRepository.delete(expense);
        expenseRepository.flush();
        outbox.record(OutboxEventType.EXPENSE_DELETED, groupId, callerId, expenseId, snapshot);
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

    private Map<User, BigDecimal> computeShares(ExpenseInput input, Map<UUID, User> members, User payer) {
        return switch (input.splitType()) {
            case EQUAL -> equalShares(input, members, payer);
            case EXACT -> exactShares(input, members);
        };
    }

    private Map<User, BigDecimal> equalShares(ExpenseInput input, Map<UUID, User> members, User payer) {
        if (input.splits() != null && !input.splits().isEmpty()) {
            throw new InvalidExpenseException("splits is only used with EXACT; use participantUserIds for EQUAL.");
        }
        List<User> participants = input.participantUserIds() == null || input.participantUserIds().isEmpty()
                ? new ArrayList<>(members.values())
                : resolveParticipants(input.participantUserIds(), members);

        // Leftover cents go to index 0 first, so put the payer there when they share the cost.
        if (participants.remove(payer)) {
            participants.addFirst(payer);
        }

        List<BigDecimal> amounts = SplitCalculator.equal(input.totalAmount(), participants.size());
        Map<User, BigDecimal> shares = new LinkedHashMap<>();
        for (int i = 0; i < participants.size(); i++) {
            shares.put(participants.get(i), amounts.get(i));
        }
        return shares;
    }

    private Map<User, BigDecimal> exactShares(ExpenseInput input, Map<UUID, User> members) {
        if (input.participantUserIds() != null && !input.participantUserIds().isEmpty()) {
            throw new InvalidExpenseException("participantUserIds is only used with EQUAL; use splits for EXACT.");
        }
        List<ExactSplitRequest> splits = input.splits() == null ? List.of() : input.splits();
        List<User> participants = resolveParticipants(splits.stream().map(ExactSplitRequest::userId).toList(), members);
        List<BigDecimal> amounts = SplitCalculator.exact(input.totalAmount(),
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

    private static User requireMember(Map<UUID, User> members, UUID callerId) {
        User caller = members.get(callerId);
        if (caller == null) {
            throw new ForbiddenException("You are not a member of this group.");
        }
        return caller;
    }

    private static User requirePayer(Map<UUID, User> members, ExpenseInput input) {
        User payer = members.get(input.paidByUserId());
        if (payer == null) {
            throw new InvalidExpenseException("paidByUserId must be a member of this group.");
        }
        return payer;
    }

    /** Whoever added the expense, whoever paid for it, or a group owner. */
    private void requireCanChange(UUID callerId, UUID groupId, Expense expense) {
        boolean allowed = callerId.equals(expense.getCreatedBy().getId())
                || callerId.equals(expense.getPaidBy().getId())
                || memberRepository.findByGroupIdAndUserId(groupId, callerId)
                        .map(m -> m.getRole() == GroupRole.OWNER)
                        .orElse(false);
        if (!allowed) {
            throw new ForbiddenException(
                    "Only the person who added or paid for this expense, or a group owner, can change it.");
        }
    }

    private Expense findExpense(UUID groupId, UUID expenseId) {
        return expenseRepository.findById(expenseId)
                .filter(e -> e.getGroup().getId().equals(groupId))
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found."));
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
