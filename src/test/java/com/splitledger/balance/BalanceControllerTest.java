package com.splitledger.balance;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.splitledger.balance.dto.GroupBalancesResponse;
import com.splitledger.balance.dto.GroupBalancesResponse.MemberBalance;
import com.splitledger.balance.dto.GroupBalancesResponse.SuggestedTransfer;
import com.splitledger.common.error.ForbiddenException;
import com.splitledger.security.JwtService;
import com.splitledger.security.WebSecurityTestConfig;

@WebMvcTest(BalanceController.class)
@Import(WebSecurityTestConfig.class)
class BalanceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private BalanceService balanceService;

    private final UUID userId = UUID.randomUUID();
    private final UUID bobId = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();

    private String bearer() {
        return "Bearer " + jwtService.issueToken(userId, "alice@example.com");
    }

    @Test
    void memberGetsBalancesAndSuggestedTransfers() throws Exception {
        when(balanceService.getBalances(userId, groupId)).thenReturn(new GroupBalancesResponse(groupId, "USD",
                List.of(new MemberBalance(userId, "Alice", new BigDecimal("30.00")),
                        new MemberBalance(bobId, "Bob", new BigDecimal("-30.00"))),
                List.of(new SuggestedTransfer(bobId, "Bob", userId, "Alice", new BigDecimal("30.00")))));

        mockMvc.perform(get("/api/groups/{g}/balances", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.balances[1].netBalance").value(-30.00))
                .andExpect(jsonPath("$.suggestedTransfers[0].fromName").value("Bob"))
                .andExpect(jsonPath("$.suggestedTransfers[0].toName").value("Alice"))
                .andExpect(jsonPath("$.suggestedTransfers[0].amount").value(30.00));
    }

    @Test
    void nonMemberGets403Problem() throws Exception {
        when(balanceService.getBalances(userId, groupId))
                .thenThrow(new ForbiddenException("You are not a member of this group."));

        mockMvc.perform(get("/api/groups/{g}/balances", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("You are not a member of this group."));
    }

    @Test
    void requestWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/groups/{g}/balances", groupId))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(balanceService);
    }
}
