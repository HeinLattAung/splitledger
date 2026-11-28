package com.splitledger.balance;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.balance.dto.GroupBalancesResponse;
import com.splitledger.security.AuthenticatedUser;

@RestController
public class BalanceController {

    private final BalanceService balanceService;

    public BalanceController(BalanceService balanceService) {
        this.balanceService = balanceService;
    }

    @GetMapping("/api/groups/{groupId}/balances")
    public GroupBalancesResponse getBalances(@AuthenticationPrincipal AuthenticatedUser caller,
                                             @PathVariable UUID groupId) {
        return balanceService.getBalances(caller.id(), groupId);
    }
}
