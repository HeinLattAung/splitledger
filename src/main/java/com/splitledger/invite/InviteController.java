package com.splitledger.invite;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.invite.dto.InviteDtos.CreateInviteRequest;
import com.splitledger.invite.dto.InviteDtos.InviteAccepted;
import com.splitledger.invite.dto.InviteDtos.InviteCreated;
import com.splitledger.invite.dto.InviteDtos.InvitePreview;
import com.splitledger.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
public class InviteController {

    private final InviteService inviteService;

    public InviteController(InviteService inviteService) {
        this.inviteService = inviteService;
    }

    /** Make an invite link (owners only). The body is optional. */
    @PostMapping("/api/groups/{groupId}/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public InviteCreated createInvite(@AuthenticationPrincipal AuthenticatedUser caller,
                                      @PathVariable UUID groupId,
                                      @Valid @RequestBody(required = false) CreateInviteRequest request) {
        return inviteService.createInvite(caller.id(), groupId, request == null ? null : request.expiresInDays());
    }

    /** Stop a link from working (owners only). */
    @DeleteMapping("/api/groups/{groupId}/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvite(@AuthenticationPrincipal AuthenticatedUser caller,
                             @PathVariable UUID groupId,
                             @PathVariable UUID inviteId) {
        inviteService.revokeInvite(caller.id(), groupId, inviteId);
    }

    /** See which group a link is for before joining. */
    @GetMapping("/api/invites/{code}")
    public InvitePreview preview(@AuthenticationPrincipal AuthenticatedUser caller, @PathVariable String code) {
        return inviteService.preview(caller.id(), code);
    }

    /** Join the group the link is for. */
    @PostMapping("/api/invites/{code}/accept")
    public InviteAccepted accept(@AuthenticationPrincipal AuthenticatedUser caller, @PathVariable String code) {
        return inviteService.accept(caller.id(), code);
    }
}
