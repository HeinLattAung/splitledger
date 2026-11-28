package com.splitledger.settlement;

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
import com.splitledger.group.ExpenseGroup;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMember;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.group.GroupRole;
import com.splitledger.settlement.dto.CreateSettlementRequest;
import com.splitledger.settlement.dto.SettlementResponse;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;

@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 28);

    @Mock
    private SettlementRepository settlementRepository;
    @Mock
    private ExpenseGroupRepository groupRepository;
    @Mock
    private GroupMemberRepository memberRepository;
    @Mock
    private OutboxEventRecorder outbox;
    @InjectMocks
    private SettlementService settlementService;

    private User alice;
    private User bob;
    private User outsider;
    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        alice = withId(new User("alice@example.com", "Alice", "hash", "USD"));
        bob = withId(new User("bob@example.com", "Bob", "hash", "USD"));
        outsider = withId(new User("eve@example.com", "Eve", "hash", "USD"));
        group = withId(new ExpenseGroup("Trip", null, "EUR", alice));
    }

    private void givenMembers() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findWithUserByGroupId(group.getId())).thenReturn(List.of(
                new GroupMember(group, alice, GroupRole.OWNER),
                new GroupMember(group, bob, GroupRole.MEMBER)));
    }

    private static CreateSettlementRequest request(User payer, User payee, String amount) {
        return new CreateSettlementRequest(payer.getId(), payee.getId(), new BigDecimal(amount), DATE, "  cash  ");
    }

    @Test
    void memberRecordsSettlementInGroupCurrency() {
        givenMembers();
        when(settlementRepository.saveAndFlush(any(Settlement.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        // Alice (the payee) records that Bob paid her.
        SettlementResponse response = settlementService.recordSettlement(alice.getId(), group.getId(),
                request(bob, alice, "30"));

        ArgumentCaptor<Settlement> saved = ArgumentCaptor.forClass(Settlement.class);
        verify(settlementRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getPayer()).isSameAs(bob);
        assertThat(saved.getValue().getPayee()).isSameAs(alice);
        assertThat(saved.getValue().getCreatedBy()).isSameAs(alice);
        assertThat(saved.getValue().getAmount()).isEqualTo(new BigDecimal("30.00"));
        assertThat(saved.getValue().getNote()).isEqualTo("cash");
        assertThat(response.currency()).isEqualTo("EUR");
    }

    @Test
    void recordingASettlementRecordsASettlementRecordedOutboxEvent() {
        givenMembers();
        when(settlementRepository.saveAndFlush(any(Settlement.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        SettlementResponse response = settlementService.recordSettlement(alice.getId(), group.getId(),
                request(bob, alice, "30"));

        verify(outbox).record(OutboxEventType.SETTLEMENT_RECORDED, group.getId(), alice.getId(), response.id(), response);
    }

    @Test
    void rejectedSettlementRecordsNoOutboxEvent() {
        givenMembers();

        assertThatThrownBy(() -> settlementService.recordSettlement(outsider.getId(), group.getId(),
                request(bob, alice, "10.00")))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(outbox);
    }

    @Test
    void payerAndPayeeMustDiffer() {
        givenMembers();

        assertThatThrownBy(() -> settlementService.recordSettlement(alice.getId(), group.getId(),
                request(bob, bob, "10.00")))
                .isInstanceOf(InvalidSettlementException.class)
                .extracting(e -> ((InvalidSettlementException) e).getDetail())
                .isEqualTo("payerId and payeeId must be different members.");
        verify(settlementRepository, never()).saveAndFlush(any());
    }

    @Test
    void payerMustBeMember() {
        givenMembers();

        assertThatThrownBy(() -> settlementService.recordSettlement(alice.getId(), group.getId(),
                request(outsider, alice, "10.00")))
                .isInstanceOf(InvalidSettlementException.class)
                .extracting(e -> ((InvalidSettlementException) e).getDetail())
                .isEqualTo("payerId must be a member of this group.");
        verify(settlementRepository, never()).saveAndFlush(any());
    }

    @Test
    void payeeMustBeMember() {
        givenMembers();

        assertThatThrownBy(() -> settlementService.recordSettlement(alice.getId(), group.getId(),
                request(alice, outsider, "10.00")))
                .isInstanceOf(InvalidSettlementException.class)
                .extracting(e -> ((InvalidSettlementException) e).getDetail())
                .isEqualTo("payeeId must be a member of this group.");
    }

    @Test
    void nonMemberCannotRecordSettlement() {
        givenMembers();

        assertThatThrownBy(() -> settlementService.recordSettlement(outsider.getId(), group.getId(),
                request(bob, alice, "10.00")))
                .isInstanceOf(ForbiddenException.class);
        verify(settlementRepository, never()).saveAndFlush(any());
    }

    @Test
    void nonMemberCannotListSettlements() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), outsider.getId())).thenReturn(false);

        assertThatThrownBy(() -> settlementService.listSettlements(outsider.getId(), group.getId()))
                .isInstanceOf(ForbiddenException.class);
        verify(settlementRepository, never()).findByGroupIdOrderBySettlementDateDescCreatedAtDesc(any());
    }

    @Test
    void memberListsSettlements() {
        Settlement settlement = withId(new Settlement(group, bob, alice, new BigDecimal("30.0000"), "EUR",
                DATE, null, alice));
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.existsByGroupIdAndUserId(group.getId(), bob.getId())).thenReturn(true);
        when(settlementRepository.findByGroupIdOrderBySettlementDateDescCreatedAtDesc(group.getId()))
                .thenReturn(List.of(settlement));

        List<SettlementResponse> settlements = settlementService.listSettlements(bob.getId(), group.getId());

        assertThat(settlements).singleElement()
                .satisfies(s -> assertThat(s.amount()).isEqualTo(new BigDecimal("30.00")));
    }

    @Test
    void unknownGroupIsNotFound() {
        UUID missing = UUID.randomUUID();
        when(groupRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> settlementService.recordSettlement(alice.getId(), missing,
                request(bob, alice, "10.00")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // --- undo a payment ---

    /** Bob paid Alice 30.00; Bob recorded it. */
    private Settlement existingSettlement() {
        Settlement settlement = withId(new Settlement(group, bob, alice, new BigDecimal("30.00"), "EUR",
                DATE, null, bob));
        when(settlementRepository.findById(settlement.getId())).thenReturn(Optional.of(settlement));
        return settlement;
    }

    @Test
    void payeeCanUndoAPaymentAndAnEventIsRecorded() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        // Alice is the payee; give her the plain MEMBER role so the payee rule is what allows it.
        when(memberRepository.findByGroupIdAndUserId(group.getId(), alice.getId()))
                .thenReturn(Optional.of(new GroupMember(group, alice, GroupRole.MEMBER)));
        Settlement settlement = existingSettlement();

        settlementService.deleteSettlement(alice.getId(), group.getId(), settlement.getId());

        verify(settlementRepository).delete(settlement);
        verify(outbox).record(eq(OutboxEventType.SETTLEMENT_DELETED), eq(group.getId()), eq(alice.getId()),
                eq(settlement.getId()), any(SettlementResponse.class));
    }

    @Test
    void memberNotInvolvedInThePaymentCannotUndoIt() {
        User carol = withId(new User("carol@example.com", "Carol", "hash", "USD"));
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), carol.getId()))
                .thenReturn(Optional.of(new GroupMember(group, carol, GroupRole.MEMBER)));
        Settlement settlement = existingSettlement();

        assertThatThrownBy(() -> settlementService.deleteSettlement(carol.getId(), group.getId(), settlement.getId()))
                .isInstanceOf(ForbiddenException.class);
        verify(settlementRepository, never()).delete(any(Settlement.class));
        verifyNoInteractions(outbox);
    }

    @Test
    void nonMemberCannotUndoAPayment() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), outsider.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> settlementService.deleteSettlement(outsider.getId(), group.getId(), UUID.randomUUID()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void paymentFromAnotherGroupIsNotFound() {
        when(groupRepository.findById(group.getId())).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(group.getId(), alice.getId()))
                .thenReturn(Optional.of(new GroupMember(group, alice, GroupRole.OWNER)));
        ExpenseGroup other = withId(new ExpenseGroup("Other", null, "EUR", alice));
        Settlement foreign = withId(new Settlement(other, bob, alice, new BigDecimal("5.00"), "EUR", DATE, null, bob));
        when(settlementRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> settlementService.deleteSettlement(alice.getId(), group.getId(), foreign.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
