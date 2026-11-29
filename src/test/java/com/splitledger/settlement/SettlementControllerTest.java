package com.splitledger.settlement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.security.JwtService;
import com.splitledger.security.WebSecurityTestConfig;
import com.splitledger.settlement.dto.CreateSettlementRequest;
import com.splitledger.settlement.dto.SettlementResponse;

@WebMvcTest(SettlementController.class)
@Import(WebSecurityTestConfig.class)
class SettlementControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private SettlementService settlementService;

    private final UUID userId = UUID.randomUUID();
    private final UUID otherId = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();

    private String bearer() {
        return "Bearer " + jwtService.issueToken(userId, "alice@example.com");
    }

    private String body(String amount) {
        return """
                {"payerId":"%s","payeeId":"%s","amount":%s,"settlementDate":"2026-11-28"}
                """.formatted(otherId, userId, amount);
    }

    private SettlementResponse sample() {
        return new SettlementResponse(UUID.randomUUID(), groupId,
                new SettlementResponse.Party(otherId, "Bob"), new SettlementResponse.Party(userId, "Alice"),
                new BigDecimal("30.00"), "USD", LocalDate.of(2026, 11, 28), null, userId, Instant.now());
    }

    @Test
    void recordSettlementReturns201() throws Exception {
        when(settlementService.recordSettlement(eq(userId), eq(groupId), any(CreateSettlementRequest.class)))
                .thenReturn(sample());

        mockMvc.perform(post("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body("30.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payer.fullName").value("Bob"))
                .andExpect(jsonPath("$.payee.fullName").value("Alice"))
                .andExpect(jsonPath("$.amount").value(30.00));
    }

    @Test
    void zeroAmountIsRejectedWith400() throws Exception {
        mockMvc.perform(post("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body("0")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.amount").value("must be at least 0.01"));
        verifyNoInteractions(settlementService);
    }

    @Test
    void amountWithMoreThanTwoDecimalsIsRejectedWith400() throws Exception {
        mockMvc.perform(post("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body("10.001")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").value("must have at most 15 digits before the point and 2 after"));
        verifyNoInteractions(settlementService);
    }

    @Test
    void missingFieldsAreRejectedWith400() throws Exception {
        mockMvc.perform(post("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.payerId").exists())
                .andExpect(jsonPath("$.errors.payeeId").exists())
                .andExpect(jsonPath("$.errors.settlementDate").exists());
        verifyNoInteractions(settlementService);
    }

    @Test
    void samePayerAndPayeeReturns400Problem() throws Exception {
        when(settlementService.recordSettlement(eq(userId), eq(groupId), any(CreateSettlementRequest.class)))
                .thenThrow(new InvalidSettlementException("payerId and payeeId must be different members."));

        mockMvc.perform(post("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body("10.00")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Invalid settlement"))
                .andExpect(jsonPath("$.detail").value("payerId and payeeId must be different members."));
    }

    @Test
    void nonMemberRecordingSettlementGets403() throws Exception {
        when(settlementService.recordSettlement(eq(userId), eq(groupId), any(CreateSettlementRequest.class)))
                .thenThrow(new ForbiddenException("You are not a member of this group."));

        mockMvc.perform(post("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body("10.00")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void nonMemberListingSettlementsGets403() throws Exception {
        when(settlementService.listSettlements(userId, groupId))
                .thenThrow(new ForbiddenException("You are not a member of this group."));

        mockMvc.perform(get("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden());
    }

    @Test
    void memberListsSettlements() throws Exception {
        when(settlementService.listSettlements(userId, groupId)).thenReturn(List.of(sample()));

        mockMvc.perform(get("/api/groups/{g}/settlements", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].amount").value(30.00));
    }

    @Test
    void requestWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/groups/{g}/settlements", groupId))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(settlementService);
    }
}
