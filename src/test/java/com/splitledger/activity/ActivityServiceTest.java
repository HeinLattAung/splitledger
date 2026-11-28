package com.splitledger.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Limit;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.activity.dto.ActivityPage;
import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.outbox.OutboxEvent;
import com.splitledger.outbox.OutboxEventRepository;
import com.splitledger.outbox.OutboxEventType;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

import tools.jackson.databind.json.JsonMapper;

class ActivityServiceTest {

    private final OutboxEventRepository events = mock(OutboxEventRepository.class);
    private final ExpenseGroupRepository groups = mock(ExpenseGroupRepository.class);
    private final GroupMemberRepository members = mock(GroupMemberRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ActivityService service = new ActivityService(events, groups, members, users,
            JsonMapper.builder().build());

    private final UUID groupId = UUID.randomUUID();
    private User mai;

    @BeforeEach
    void setUp() {
        mai = new User("mai@example.com", "Mai", "hash", "EUR");
        ReflectionTestUtils.setField(mai, "id", UUID.randomUUID());
        when(groups.existsById(groupId)).thenReturn(true);
        when(members.existsByGroupIdAndUserId(groupId, mai.getId())).thenReturn(true);
        when(users.findAllById(any())).thenReturn(List.of(mai));
    }

    private OutboxEvent event(int minutesAgo, String description) {
        OutboxEvent event = new OutboxEvent(OutboxEventType.EXPENSE_CREATED, groupId, mai.getId(), UUID.randomUUID(),
                "{\"description\":\"" + description + "\",\"totalAmount\":60.00}");
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(event, "createdAt", Instant.parse("2026-11-29T10:00:00Z").minusSeconds(60L * minutesAgo));
        return event;
    }

    @Test
    void returnsEventsWithActorNameAndPayloadAsJson() {
        when(events.findGroupActivity(groupId, Limit.of(31))).thenReturn(List.of(event(1, "Tram tickets")));

        ActivityPage page = service.getActivity(mai.getId(), groupId, null, null);

        assertThat(page.items()).singleElement().satisfies(item -> {
            assertThat(item.type()).isEqualTo("EXPENSE_CREATED");
            assertThat(item.actor().fullName()).isEqualTo("Mai");
            assertThat(item.data().get("description").asString()).isEqualTo("Tram tickets");
            assertThat(item.data().get("totalAmount").decimalValue()).isEqualByComparingTo("60.00");
        });
        assertThat(page.nextBefore()).isNull();
    }

    @Test
    void aFullPageReturnsACursorToTheNextOne() {
        List<OutboxEvent> rows = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            rows.add(event(i, "Expense " + i));
        }
        // limit 2 → the service asks for 3 to see whether more exist
        when(events.findGroupActivity(groupId, Limit.of(3))).thenReturn(rows);

        ActivityPage page = service.getActivity(mai.getId(), groupId, 2, null);

        assertThat(page.items()).hasSize(2);
        assertThat(page.nextBefore()).isEqualTo(rows.get(1).getId());
    }

    @Test
    void cursorPagesContinueStrictlyBeforeTheCursorEvent() {
        OutboxEvent cursor = event(5, "Cursor");
        when(events.findById(cursor.getId())).thenReturn(Optional.of(cursor));
        when(events.findGroupActivityBefore(groupId, cursor.getCreatedAt(), cursor.getId(), Limit.of(31)))
                .thenReturn(List.of(event(6, "Older")));

        ActivityPage page = service.getActivity(mai.getId(), groupId, null, cursor.getId());

        assertThat(page.items()).extracting(i -> i.data().get("description").asString()).containsExactly("Older");
    }

    @Test
    void limitIsClampedToTheAllowedRange() {
        when(events.findGroupActivity(eq(groupId), any(Limit.class))).thenReturn(List.of());

        service.getActivity(mai.getId(), groupId, 10_000, null);
        verify(events).findGroupActivity(groupId, Limit.of(ActivityService.MAX_LIMIT + 1));

        service.getActivity(mai.getId(), groupId, 0, null);
        verify(events).findGroupActivity(groupId, Limit.of(2));
    }

    @Test
    void aCursorFromAnotherGroupIsRejected() {
        OutboxEvent foreign = new OutboxEvent(OutboxEventType.EXPENSE_CREATED, UUID.randomUUID(), mai.getId(),
                UUID.randomUUID(), "{}");
        ReflectionTestUtils.setField(foreign, "id", UUID.randomUUID());
        when(events.findById(foreign.getId())).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.getActivity(mai.getId(), groupId, null, foreign.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void nonMembersCannotSeeTheFeed() {
        UUID outsider = UUID.randomUUID();
        when(members.existsByGroupIdAndUserId(groupId, outsider)).thenReturn(false);

        assertThatThrownBy(() -> service.getActivity(outsider, groupId, null, null))
                .isInstanceOf(ForbiddenException.class);
        verify(events, never()).findGroupActivity(any(), any());
    }
}
