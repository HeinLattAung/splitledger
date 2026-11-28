package com.splitledger.group;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.group.dto.AddMemberRequest;
import com.splitledger.group.dto.CreateGroupRequest;
import com.splitledger.group.dto.GroupDetailResponse;
import com.splitledger.group.dto.GroupSummaryResponse;
import com.splitledger.group.dto.MemberResponse;
import com.splitledger.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    public ResponseEntity<GroupDetailResponse> createGroup(@AuthenticationPrincipal AuthenticatedUser caller,
                                                           @Valid @RequestBody CreateGroupRequest request) {
        GroupDetailResponse group = groupService.createGroup(caller.id(), request);
        return ResponseEntity.created(URI.create("/api/groups/" + group.id())).body(group);
    }

    @GetMapping
    public List<GroupSummaryResponse> listGroups(@AuthenticationPrincipal AuthenticatedUser caller) {
        return groupService.listGroups(caller.id());
    }

    @GetMapping("/{groupId}")
    public GroupDetailResponse getGroup(@AuthenticationPrincipal AuthenticatedUser caller,
                                        @PathVariable UUID groupId) {
        return groupService.getGroup(caller.id(), groupId);
    }

    @PostMapping("/{groupId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse addMember(@AuthenticationPrincipal AuthenticatedUser caller,
                                    @PathVariable UUID groupId,
                                    @Valid @RequestBody AddMemberRequest request) {
        return groupService.addMember(caller.id(), groupId, request);
    }
}
