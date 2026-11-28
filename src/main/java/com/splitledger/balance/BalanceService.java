package com.splitledger.balance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.balance.dto.GroupBalancesResponse;
import com.splitledger.balance.dto.GroupBalancesResponse.MemberBalance;
import com.splitledger.balance.dto.GroupBalancesResponse.SuggestedTransfer;
import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;

@Service
public class BalanceService {

    private final BalanceQueryRepository balanceQueries;
    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;

    public BalanceService(BalanceQueryRepository balanceQueries, ExpenseGroupRepository groupRepository,
                          GroupMemberRepository memberRepository) {
        this.balanceQueries = balanceQueries;
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
    }

    /**
     * Net balance per member, in the group's currency:
     * <pre>
     *   net = expenses paid - shares owed + settlements paid - settlements received
     * </pre>
     * Positive means the group owes you; negative means you owe the group. Paying a
     * settlement raises your balance (you handed money over) and receiving one lowers it,
     * so a settlement moves both people towards zero. All nets sum to exactly zero.
     */
    @Transactional(readOnly = true)
    public GroupBalancesResponse getBalances(UUID callerId, UUID groupId) {
        ExpenseGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found."));
        List<GroupMember> members = memberRepository.findWithUserByGroupId(groupId);

        Map<UUID, String> names = new LinkedHashMap<>();
        Map<UUID, BigDecimal> net = new LinkedHashMap<>();
        for (GroupMember member : members) {
            names.put(member.getUser().getId(), member.getUser().getDisplayName());
            net.put(member.getUser().getId(), BigDecimal.ZERO);
        }
        if (!names.containsKey(callerId)) {
            throw new ForbiddenException("You are not a member of this group.");
        }

        add(net, balanceQueries.sumExpensesPaid(groupId), BigDecimal.ONE);
        add(net, balanceQueries.sumSharesOwed(groupId), BigDecimal.ONE.negate());
        add(net, balanceQueries.sumSettlementsPaid(groupId), BigDecimal.ONE);
        add(net, balanceQueries.sumSettlementsReceived(groupId), BigDecimal.ONE.negate());
        // Stored as NUMERIC(19, 4) but always written with 2 decimals, so this never changes a value.
        net.replaceAll((userId, amount) -> amount.setScale(2, RoundingMode.HALF_EVEN));

        List<MemberBalance> balances = net.entrySet().stream()
                .map(e -> new MemberBalance(e.getKey(), names.get(e.getKey()), e.getValue()))
                .toList();
        List<SuggestedTransfer> transfers = DebtSimplifier.simplify(net).stream()
                .map(t -> new SuggestedTransfer(t.fromUserId(), names.get(t.fromUserId()),
                        t.toUserId(), names.get(t.toUserId()), t.amount()))
                .toList();
        return new GroupBalancesResponse(group.getId(), group.getCurrency(), balances, transfers);
    }

    /** Adds {@code sign * amount} per user; users no longer in the group still get a balance. */
    private static void add(Map<UUID, BigDecimal> net, List<UserAmount> rows, BigDecimal sign) {
        for (UserAmount row : rows) {
            net.merge(row.userId(), row.amount().multiply(sign), BigDecimal::add);
        }
    }
}
