package com.splitledger.expense;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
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

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.expense.dto.CreateExpenseRequest;
import com.splitledger.expense.dto.ExactSplitRequest;
import com.splitledger.expense.dto.ExpenseResponse;
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.group.GroupRole;
import com.splitledger.expense.dto.UpdateExpenseRequest;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 28);

    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private ExpenseGroupRepository groupRepository;
    @Mock
    private GroupMemberRepository memberRepository;
    @Mock
    private OutboxEventRecorder outbox;
    @Mock
    private EntityManager entityManager;
    @InjectMocks
    private ExpenseService expenseService;

    private User alice;
    private User bob;
    private User carol;
    private User outsider;
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        alice = withId(new User("alice@example.com", "Alice", "hash", "USD"));
        bob = withId(new User("bob@example.com", "Bob", "hash", "USD"));
        carol = withId(new User("carol@example.com", "Carol", "hash", "USD"));
        outsider = withId(new User("eve@example.com", "Eve", "hash", "USD"));
        group = withId(new ExpenseGroup("Trip", null, "USD", alice));
    }

    /** Group exists and has alice (owner), bob, carol, in that join order. */
    private void givenGroupWithThreeMembers() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findWithUserByGroupId(group.getId())).thenReturn(List.of(
                new GroupMember(group, alice, GroupRole.OWNER),
                new GroupMember(group, bob, GroupRole.MEMBER),
                new GroupMember(group, carol, GroupRole.MEMBER)));
    }

    private void givenSaveReturnsEntity() {
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenAnswer(inv -> withId(inv.getArgument(0)));
    }

    private static CreateExpenseRequest equal(String total, UUID paidBy, List<UUID> participants) {
        return new CreateExpenseRequest("Dinner", new BigDecimal(total), DATE, paidBy, SplitType.EQUAL,
                participants, null);
    }

    private static CreateExpenseRequest exact(String total, UUID paidBy, ExactSplitRequest... splits) {
        return new CreateExpenseRequest("Dinner", new BigDecimal(total), DATE, paidBy, SplitType.EXACT,
                null, List.of(splits));
    }

    private static BigDecimal shareOf(ExpenseResponse response, User user) {
        return response.splits().stream()
                .filter(s -> s.userId().equals(user.getId()))
                .findFirst().orElseThrow()
                .amount();
    }

    @Test
    void equalSplitOf100Among3GivesLeftoverCentToPayer() {
        givenGroupWithThreeMembers();
        givenSaveReturnsEntity();

        // Bob pays and is second in join order; he still receives the leftover cent.
        ExpenseResponse response = expenseService.createExpense(alice.getId(), group.getId(),
                equal("100.00", bob.getId(), null));

        assertThat(shareOf(response, bob)).isEqualByComparingTo("33.34");
        assertThat(shareOf(response, alice)).isEqualByComparingTo("33.33");
        assertThat(shareOf(response, carol)).isEqualByComparingTo("33.33");
        assertThat(response.splits().stream().map(ExpenseResponse.Share::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("100.00");
        assertThat(response.currency()).isEqualTo("USD");
        assertThat(response.createdBy()).isEqualTo(alice.getId());
    }

    @Test
    void equalSplitWhenPayerIsNotParticipatingGivesLeftoverToFirstListedParticipant() {
        givenGroupWithThreeMembers();
        givenSaveReturnsEntity();

        ExpenseResponse response = expenseService.createExpense(alice.getId(), group.getId(),
                equal("100.00", alice.getId(), List.of(carol.getId(), bob.getId())));

        assertThat(response.splits()).hasSize(2);
        assertThat(shareOf(response, carol)).isEqualByComparingTo("50.00");
        assertThat(shareOf(response, bob)).isEqualByComparingTo("50.00");

        ExpenseResponse odd = expenseService.createExpense(alice.getId(), group.getId(),
                equal("0.05", alice.getId(), List.of(carol.getId(), bob.getId())));
        assertThat(shareOf(odd, carol)).isEqualByComparingTo("0.03");
        assertThat(shareOf(odd, bob)).isEqualByComparingTo("0.02");
    }

    @Test
    void expenseAndSplitsAreSavedTogetherAsOneAggregate() {
        givenGroupWithThreeMembers();
        givenSaveReturnsEntity();

        expenseService.createExpense(alice.getId(), group.getId(), equal("90.00", alice.getId(), null));

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getSplits()).hasSize(3)
                .allSatisfy(split -> assertThat(split.getAmount()).isEqualByComparingTo("30.00"));
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("90.00");
    }

    @Test
    void exactSplitThatAddsUpIsSaved() {
        givenGroupWithThreeMembers();
        givenSaveReturnsEntity();

        ExpenseResponse response = expenseService.createExpense(alice.getId(), group.getId(),
                exact("100.00", alice.getId(),
                        new ExactSplitRequest(alice.getId(), new BigDecimal("50.00")),
                        new ExactSplitRequest(bob.getId(), new BigDecimal("30.00")),
                        new ExactSplitRequest(carol.getId(), new BigDecimal("20.00"))));

        assertThat(shareOf(response, bob)).isEqualByComparingTo("30.00");
    }

    @Test
    void creatingAnExpenseRecordsAnExpenseCreatedOutboxEventWithTheResponseAsPayload() {
        givenGroupWithThreeMembers();
        givenSaveReturnsEntity();

        ExpenseResponse response = expenseService.createExpense(alice.getId(), group.getId(),
                equal("90.00", alice.getId(), null));

        verify(outbox).record(OutboxEventType.EXPENSE_CREATED, group.getId(), alice.getId(), response.id(), response);
    }

    @Test
    void rejectedExpenseRecordsNoOutboxEvent() {
        givenGroupWithThreeMembers();

        assertThatThrownBy(() -> expenseService.createExpense(alice.getId(), group.getId(),
                equal("10.00", outsider.getId(), null)))
                .isInstanceOf(InvalidExpenseException.class);
        verifyNoInteractions(outbox);
    }

    @Test
    void exactSplitThatDoesNotAddUpIsRejectedAndNothingIsSaved() {
        givenGroupWithThreeMembers();

        assertThatThrownBy(() -> expenseService.createExpense(alice.getId(), group.getId(),
                exact("100.00", alice.getId(),
                        new ExactSplitRequest(alice.getId(), new BigDecimal("50.00")),
                        new ExactSplitRequest(bob.getId(), new BigDecimal("30.00")))))
                .isInstanceOf(InvalidExpenseException.class);
        verify(expenseRepository, never()).saveAndFlush(any());
    }

    @Test
    void nonMemberCannotCreateExpense() {
        givenGroupWithThreeMembers();

        assertThatThrownBy(() -> expenseService.createExpense(outsider.getId(), group.getId(),
                equal("10.00", alice.getId(), null)))
                .isInstanceOf(ForbiddenException.class);
        verify(expenseRepository, never()).saveAndFlush(any());
    }

    @Test
    void payerMustBeAMember() {
        givenGroupWithThreeMembers();

        assertThatThrownBy(() -> expenseService.createExpense(alice.getId(), group.getId(),
                equal("10.00", outsider.getId(), null)))
                .isInstanceOf(InvalidExpenseException.class)
                .extracting(e -> ((InvalidExpenseException) e).getDetail())
                .isEqualTo("paidByUserId must be a member of this group.");
    }

    @Test
    void participantsMustBeMembers() {
        givenGroupWithThreeMembers();

        assertThatThrownBy(() -> expenseService.createExpense(alice.getId(), group.getId(),
                equal("10.00", alice.getId(), List.of(alice.getId(), outsider.getId()))))
                .isInstanceOf(InvalidExpenseException.class);
    }

    @Test
    void duplicateParticipantIsRejected() {
        givenGroupWithThreeMembers();

        assertThatThrownBy(() -> expenseService.createExpense(alice.getId(), group.getId(),
                exact("10.00", alice.getId(),
                        new ExactSplitRequest(bob.getId(), new BigDecimal("5.00")),
                        new ExactSplitRequest(bob.getId(), new BigDecimal("5.00")))))
                .isInstanceOf(InvalidExpenseException.class);
    }

    @Test
    void mixingSplitStylesIsRejected() {
        givenGroupWithThreeMembers();
        CreateExpenseRequest request = new CreateExpenseRequest("Dinner", new BigDecimal("10.00"), DATE,
                alice.getId(), SplitType.EQUAL, null,
                List.of(new ExactSplitRequest(alice.getId(), new BigDecimal("10.00"))));

        assertThatThrownBy(() -> expenseService.createExpense(alice.getId(), group.getId(), request))
                .isInstanceOf(InvalidExpenseException.class);
    }

    @Test
    void unknownGroupIsNotFound() {
        UUID missing = UUID.randomUUID();
        when(groupRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.createExpense(alice.getId(), missing,
                equal("10.00", alice.getId(), null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void nonMemberCannotListExpenses() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), outsider.getId())).thenReturn(false);

        assertThatThrownBy(() -> expenseService.listExpenses(outsider.getId(), group.getId()))
                .isInstanceOf(ForbiddenException.class);
        verify(expenseRepository, never()).findByGroupIdOrderByExpenseDateDescCreatedAtDesc(any());
    }

    @Test
    void memberCanListExpenses() {
        Expense expense = withId(new Expense(group, alice, alice, "Taxi", new BigDecimal("12.00"), "USD", DATE));
        expense.addSplit(alice, new BigDecimal("6.00"));
        expense.addSplit(bob, new BigDecimal("6.00"));
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), bob.getId())).thenReturn(true);
        when(expenseRepository.findByGroupIdOrderByExpenseDateDescCreatedAtDesc(group.getId()))
                .thenReturn(List.of(expense));

        List<ExpenseResponse> expenses = expenseService.listExpenses(bob.getId(), group.getId());

        assertThat(expenses).singleElement()
                .satisfies(e -> assertThat(e.splits()).hasSize(2));
    }

    // --- edit and delete ---

    /** Bob added and paid 90.00 split equally; stored at version 3. */
    private Expense existingExpenseByBob() {
        Expense expense = withId(new Expense(group, bob, bob, "Dinner", new BigDecimal("90.00"), "USD", DATE));
        expense.addSplit(alice, new BigDecimal("30.00"));
        expense.addSplit(bob, new BigDecimal("30.00"));
        expense.addSplit(carol, new BigDecimal("30.00"));
        ReflectionTestUtils.setField(expense, "version", 3L);
        when(expenseRepository.findById(expense.getId())).thenReturn(Optional.of(expense));
        return expense;
    }

    private static UpdateExpenseRequest exactUpdate(long version, UUID paidBy, ExactSplitRequest... splits) {
        return new UpdateExpenseRequest(version, "Dinner and drinks", new BigDecimal("120.00"), DATE, paidBy,
                SplitType.EXACT, null, List.of(splits));
    }

    @Test
    void payerCanEditAndTheOldSplitsAreReplaced() {
        givenGroupWithThreeMembers();
        Expense expense = existingExpenseByBob();
        when(expenseRepository.saveAndFlush(expense)).thenReturn(expense);

        ExpenseResponse updated = expenseService.updateExpense(bob.getId(), group.getId(), expense.getId(),
                exactUpdate(3, bob.getId(),
                        new ExactSplitRequest(alice.getId(), new BigDecimal("60.00")),
                        new ExactSplitRequest(bob.getId(), new BigDecimal("60.00"))));

        assertThat(updated.description()).isEqualTo("Dinner and drinks");
        assertThat(updated.totalAmount()).isEqualByComparingTo("120.00");
        assertThat(updated.splits()).hasSize(2);
        assertThat(shareOf(updated, alice)).isEqualByComparingTo("60.00");
        verify(entityManager).lock(expense, LockModeType.PESSIMISTIC_FORCE_INCREMENT);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).record(eq(OutboxEventType.EXPENSE_UPDATED), eq(group.getId()), eq(bob.getId()),
                eq(expense.getId()), payload.capture());
        ExpenseService.ExpenseChange change = (ExpenseService.ExpenseChange) payload.getValue();
        assertThat(change.before().totalAmount()).isEqualByComparingTo("90.00");
        assertThat(change.before().splits()).hasSize(3);
        assertThat(change.after().totalAmount()).isEqualByComparingTo("120.00");
    }

    @Test
    void editWithAStaleVersionIsRejectedAndNothingChanges() {
        givenGroupWithThreeMembers();
        Expense expense = existingExpenseByBob();

        assertThatThrownBy(() -> expenseService.updateExpense(bob.getId(), group.getId(), expense.getId(),
                exactUpdate(2, bob.getId(), new ExactSplitRequest(bob.getId(), new BigDecimal("120.00")))))
                .isInstanceOf(org.springframework.orm.ObjectOptimisticLockingFailureException.class);
        assertThat(expense.getAmount()).isEqualByComparingTo("90.00");
        assertThat(expense.getSplits()).hasSize(3);
        verify(expenseRepository, never()).saveAndFlush(any());
        verifyNoInteractions(outbox);
    }

    @Test
    void memberWhoNeitherAddedNorPaidCannotEdit() {
        givenGroupWithThreeMembers();
        Expense expense = existingExpenseByBob();
        when(memberRepository.findByGroupIdAndUserId(group.getId(), carol.getId()))
                .thenReturn(Optional.of(new GroupMember(group, carol, GroupRole.MEMBER)));

        assertThatThrownBy(() -> expenseService.updateExpense(carol.getId(), group.getId(), expense.getId(),
                exactUpdate(3, bob.getId(), new ExactSplitRequest(bob.getId(), new BigDecimal("120.00")))))
                .isInstanceOf(ForbiddenException.class);
        verify(expenseRepository, never()).saveAndFlush(any());
    }

    @Test
    void ownerCanDeleteSomeoneElsesExpense() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), alice.getId())).thenReturn(true);
        when(memberRepository.findByGroupIdAndUserId(group.getId(), alice.getId()))
                .thenReturn(Optional.of(new GroupMember(group, alice, GroupRole.OWNER)));
        Expense expense = existingExpenseByBob();

        expenseService.deleteExpense(alice.getId(), group.getId(), expense.getId());

        verify(expenseRepository).delete(expense);
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).record(eq(OutboxEventType.EXPENSE_DELETED), eq(group.getId()), eq(alice.getId()),
                eq(expense.getId()), payload.capture());
        assertThat(((ExpenseResponse) payload.getValue()).description()).isEqualTo("Dinner");
    }

    @Test
    void memberWhoNeitherAddedNorPaidCannotDelete() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), carol.getId())).thenReturn(true);
        when(memberRepository.findByGroupIdAndUserId(group.getId(), carol.getId()))
                .thenReturn(Optional.of(new GroupMember(group, carol, GroupRole.MEMBER)));
        Expense expense = existingExpenseByBob();

        assertThatThrownBy(() -> expenseService.deleteExpense(carol.getId(), group.getId(), expense.getId()))
                .isInstanceOf(ForbiddenException.class);
        verify(expenseRepository, never()).delete(any(Expense.class));
        verifyNoInteractions(outbox);
    }

    @Test
    void expenseFromAnotherGroupIsNotFound() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), alice.getId())).thenReturn(true);
        ExpenseGroup otherGroup = withId(new ExpenseGroup("Other", null, "USD", alice));
        Expense foreign = withId(new Expense(otherGroup, alice, alice, "Elsewhere", new BigDecimal("5.00"), "USD", DATE));
        when(expenseRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> expenseService.deleteExpense(alice.getId(), group.getId(), foreign.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
