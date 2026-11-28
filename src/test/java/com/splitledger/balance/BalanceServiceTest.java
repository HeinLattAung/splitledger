package com.splitledger.balance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.balance.dto.GroupBalancesResponse;
import com.splitledger.balance.dto.GroupBalancesResponse.MemberBalance;
import com.splitledger.balance.dto.GroupBalancesResponse.SuggestedTransfer;
import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.group.GroupRole;
import com.splitledger.user.User;

@ExtendWith(MockitoExtension.class)
class BalanceServiceTest {

    @Mock
    private BalanceQueryRepository balanceQueries;
    @Mock
    private ExpenseGroupRepository groupRepository;
    @Mock
    private GroupMemberRepository memberRepository;
    @InjectMocks
    private BalanceService balanceService;

    private User alice;
    private User bob;
    private User carol;
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        alice = withId(new User("alice@example.com", "Alice", "hash", "USD"));
        bob = withId(new User("bob@example.com", "Bob", "hash", "USD"));
        carol = withId(new User("carol@example.com", "Carol", "hash", "USD"));
        group = withId(new ExpenseGroup("Trip", null, "USD", alice));
    }

    private void givenMembers() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findWithUserByGroupId(group.getId())).thenReturn(List.of(
                new GroupMember(group, alice, GroupRole.OWNER),
                new GroupMember(group, bob, GroupRole.MEMBER),
                new GroupMember(group, carol, GroupRole.MEMBER)));
    }

    private static UserAmount row(User user, String amount) {
        return new UserAmount(user.getId(), new BigDecimal(amount));
    }

    private static BigDecimal balanceOf(GroupBalancesResponse response, User user) {
        return response.balances().stream()
                .filter(b -> b.userId().equals(user.getId()))
                .map(MemberBalance::netBalance)
                .findFirst().orElseThrow();
    }

    @Test
    void netBalanceIsPaidMinusOwed() {
        givenMembers();
        // Alice paid 90.00 for dinner, split 30.00 three ways. Stored values have scale 4.
        when(balanceQueries.sumExpensesPaid(group.getId())).thenReturn(List.of(row(alice, "90.0000")));
        when(balanceQueries.sumSharesOwed(group.getId())).thenReturn(List.of(
                row(alice, "30.0000"), row(bob, "30.0000"), row(carol, "30.0000")));

        GroupBalancesResponse response = balanceService.getBalances(bob.getId(), group.getId());

        assertThat(balanceOf(response, alice)).isEqualTo(new BigDecimal("60.00"));
        assertThat(balanceOf(response, bob)).isEqualTo(new BigDecimal("-30.00"));
        assertThat(balanceOf(response, carol)).isEqualTo(new BigDecimal("-30.00"));
        assertThat(response.currency()).isEqualTo("USD");
        assertThat(response.suggestedTransfers())
                .extracting(SuggestedTransfer::fromName, SuggestedTransfer::toName, SuggestedTransfer::amount)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("Bob", "Alice", new BigDecimal("30.00")),
                        org.assertj.core.groups.Tuple.tuple("Carol", "Alice", new BigDecimal("30.00")));
    }

    @Test
    void settlementMovesPayerAndPayeeTowardsZero() {
        givenMembers();
        when(balanceQueries.sumExpensesPaid(group.getId())).thenReturn(List.of(row(alice, "90.00")));
        when(balanceQueries.sumSharesOwed(group.getId())).thenReturn(List.of(
                row(alice, "30.00"), row(bob, "30.00"), row(carol, "30.00")));
        // Bob paid Alice back his 30.00.
        when(balanceQueries.sumSettlementsPaid(group.getId())).thenReturn(List.of(row(bob, "30.00")));
        when(balanceQueries.sumSettlementsReceived(group.getId())).thenReturn(List.of(row(alice, "30.00")));

        GroupBalancesResponse response = balanceService.getBalances(alice.getId(), group.getId());

        assertThat(balanceOf(response, alice)).isEqualByComparingTo("30.00");
        assertThat(balanceOf(response, bob)).isEqualByComparingTo("0.00");
        assertThat(balanceOf(response, carol)).isEqualByComparingTo("-30.00");
        assertThat(response.suggestedTransfers()).singleElement()
                .satisfies(t -> {
                    assertThat(t.fromUserId()).isEqualTo(carol.getId());
                    assertThat(t.toUserId()).isEqualTo(alice.getId());
                    assertThat(t.amount()).isEqualByComparingTo("30.00");
                });
    }

    @Test
    void balancesAlwaysSumToZeroAndMembersWithNoActivityShowZero() {
        givenMembers();
        when(balanceQueries.sumExpensesPaid(group.getId())).thenReturn(List.of(row(alice, "100.00")));
        when(balanceQueries.sumSharesOwed(group.getId())).thenReturn(List.of(
                row(alice, "33.34"), row(bob, "33.33"), row(carol, "33.33")));
        when(balanceQueries.sumSettlementsPaid(group.getId())).thenReturn(List.of(row(carol, "50.00")));
        when(balanceQueries.sumSettlementsReceived(group.getId())).thenReturn(List.of(row(bob, "50.00")));

        GroupBalancesResponse response = balanceService.getBalances(alice.getId(), group.getId());

        assertThat(response.balances()).hasSize(3);
        assertThat(response.balances().stream().map(MemberBalance::netBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("0");
        assertThat(balanceOf(response, bob)).isEqualByComparingTo("-83.33");
        assertThat(balanceOf(response, carol)).isEqualByComparingTo("16.67");
    }

    @Test
    void emptyGroupHasZeroBalancesAndNoTransfers() {
        givenMembers();

        GroupBalancesResponse response = balanceService.getBalances(alice.getId(), group.getId());

        assertThat(response.balances()).allSatisfy(b -> assertThat(b.netBalance()).isEqualByComparingTo("0"));
        assertThat(response.suggestedTransfers()).isEmpty();
    }

    @Test
    void nonMemberCannotViewBalances() {
        givenMembers();
        UUID outsider = UUID.randomUUID();

        assertThatThrownBy(() -> balanceService.getBalances(outsider, group.getId()))
                .isInstanceOf(ForbiddenException.class);
        verify(balanceQueries, never()).sumExpensesPaid(any());
    }

    @Test
    void unknownGroupIsNotFound() {
        UUID missing = UUID.randomUUID();
        when(groupRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> balanceService.getBalances(alice.getId(), missing))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
