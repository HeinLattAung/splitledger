package com.splitledger.settlement;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.security.AuthenticatedUser;
import com.splitledger.settlement.dto.CreateSettlementRequest;
import com.splitledger.settlement.dto.SettlementResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/groups/{groupId}/settlements")
public class SettlementController {

    private final SettlementService settlementService;

    public SettlementController(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SettlementResponse recordSettlement(@AuthenticationPrincipal AuthenticatedUser caller,
                                               @PathVariable UUID groupId,
                                               @Valid @RequestBody CreateSettlementRequest request) {
        return settlementService.recordSettlement(caller.id(), groupId, request);
    }

    @GetMapping
    public List<SettlementResponse> listSettlements(@AuthenticationPrincipal AuthenticatedUser caller,
                                                    @PathVariable UUID groupId) {
        return settlementService.listSettlements(caller.id(), groupId);
    }

    /** Undo a recorded payment. */
    @DeleteMapping("/{settlementId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSettlement(@AuthenticationPrincipal AuthenticatedUser caller,
                                 @PathVariable UUID groupId,
                                 @PathVariable UUID settlementId) {
        settlementService.deleteSettlement(caller.id(), groupId, settlementId);
    }
}
