package com.splitledger.activity;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.activity.dto.ActivityPage;
import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.ExpenseGroupRepository;
import com.splitledger.group.GroupMemberRepository;
import com.splitledger.outbox.OutboxEvent;
import com.splitledger.outbox.OutboxEventRepository;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

import tools.jackson.databind.json.JsonMapper;

/**
 * A group's activity feed, read from the outbox: every expense, settlement and membership
 * change already writes an outbox event in its own transaction, so the feed can never
 * disagree with the data.
 */
@Service
public class ActivityService {

    static final int DEFAULT_LIMIT = 30;
    static final int MAX_LIMIT = 100;

    private final OutboxEventRepository events;
    private final ExpenseGroupRepository groups;
    private final GroupMemberRepository members;
    private final UserRepository users;
    private final JsonMapper jsonMapper;

    public ActivityService(OutboxEventRepository events, ExpenseGroupRepository groups,
                           GroupMemberRepository members, UserRepository users, JsonMapper jsonMapper) {
        this.events = events;
        this.groups = groups;
        this.members = members;
        this.users = users;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(readOnly = true)
    public ActivityPage getActivity(UUID callerId, UUID groupId, Integer limit, UUID before) {
        if (!groups.existsById(groupId)) {
            throw new ResourceNotFoundException("Group not found.");
        }
        if (!members.existsByGroupIdAndUserId(groupId, callerId)) {
            throw new ForbiddenException("You are not a member of this group.");
        }
        int pageSize = limit == null ? DEFAULT_LIMIT : Math.clamp(limit, 1, MAX_LIMIT);
        // Fetch one extra row to know whether an older page exists.
        Limit fetch = Limit.of(pageSize + 1);

        List<OutboxEvent> rows;
        if (before == null) {
            rows = events.findGroupActivity(groupId, fetch);
        } else {
            OutboxEvent cursor = events.findById(before)
                    .filter(e -> groupId.equals(e.getGroupId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Activity cursor not found in this group."));
            rows = events.findGroupActivityBefore(groupId, cursor.getCreatedAt(), cursor.getId(), fetch);
        }

        boolean hasMore = rows.size() > pageSize;
        List<OutboxEvent> page = hasMore ? rows.subList(0, pageSize) : rows;
        Map<UUID, User> actors = users.findAllById(page.stream()
                        .map(OutboxEvent::getActorId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));

        List<ActivityPage.Item> items = page.stream().map(e -> {
            User actor = e.getActorId() == null ? null : actors.get(e.getActorId());
            return new ActivityPage.Item(e.getId(), e.getEventType(),
                    actor == null ? null : new ActivityPage.Actor(actor.getId(), actor.getDisplayName()),
                    e.getCreatedAt(), jsonMapper.readTree(e.getPayload()));
        }).toList();
        return new ActivityPage(items, hasMore ? page.getLast().getId() : null);
    }
}
