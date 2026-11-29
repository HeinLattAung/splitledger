package com.splitledger.expense;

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
import com.splitledger.expense.dto.CreateExpenseRequest;
import com.splitledger.expense.dto.ExpenseResponse;
import com.splitledger.security.JwtService;
import com.splitledger.security.WebSecurityTestConfig;

@WebMvcTest(ExpenseController.class)
@Import(WebSecurityTestConfig.class)
class ExpenseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ExpenseService expenseService;

    private final UUID userId = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();

    private String bearer() {
        return "Bearer " + jwtService.issueToken(userId, "alice@example.com");
    }

    private String equalBody(String total) {
        return """
                {"description":"Dinner","totalAmount":%s,"expenseDate":"2026-11-28",
                 "paidByUserId":"%s","splitType":"EQUAL"}
                """.formatted(total, userId);
    }

    private String exactBody(String total, String a, String b) {
        UUID other = UUID.randomUUID();
        return """
                {"description":"Dinner","totalAmount":%s,"expenseDate":"2026-11-28",
                 "paidByUserId":"%s","splitType":"EXACT",
                 "splits":[{"userId":"%s","amount":%s},{"userId":"%s","amount":%s}]}
                """.formatted(total, userId, userId, a, other, b);
    }

    private ExpenseResponse sampleResponse() {
        UUID bob = UUID.randomUUID();
        UUID carol = UUID.randomUUID();
        return new ExpenseResponse(UUID.randomUUID(), groupId, "Dinner", new BigDecimal("100.00"), "USD",
                LocalDate.of(2026, 11, 28), new ExpenseResponse.Party(userId, "Alice"), userId, Instant.now(), 0,
                List.of(new ExpenseResponse.Share(userId, "Alice", new BigDecimal("33.34")),
                        new ExpenseResponse.Share(bob, "Bob", new BigDecimal("33.33")),
                        new ExpenseResponse.Share(carol, "Carol", new BigDecimal("33.33"))));
    }

    @Test
    void createEqualExpenseReturns201WithRoundedSplits() throws Exception {
        when(expenseService.createExpense(eq(userId), eq(groupId), any(CreateExpenseRequest.class)))
                .thenReturn(sampleResponse());

        mockMvc.perform(post("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(equalBody("100.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(100.00))
                .andExpect(jsonPath("$.splits[0].amount").value(33.34))
                .andExpect(jsonPath("$.splits[1].amount").value(33.33))
                .andExpect(jsonPath("$.splits[2].amount").value(33.33));
    }

    @Test
    void exactSplitMismatchReturns400Problem() throws Exception {
        when(expenseService.createExpense(eq(userId), eq(groupId), any(CreateExpenseRequest.class)))
                .thenThrow(new InvalidExpenseException("Split amounts add up to 90.00 but totalAmount is 100.00."));

        mockMvc.perform(post("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(exactBody("100.00", "60.00", "30.00")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Invalid expense"))
                .andExpect(jsonPath("$.detail").value("Split amounts add up to 90.00 but totalAmount is 100.00."));
    }

    @Test
    void negativeExactSplitAmountIsRejectedBy400ValidationBeforeService() throws Exception {
        mockMvc.perform(post("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(exactBody("100.00", "110.00", "-10.00")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors['splits[1].amount']").value("must not be negative"));
        verifyNoInteractions(expenseService);
    }

    @Test
    void amountWithMoreThanTwoDecimalsIsRejected() throws Exception {
        mockMvc.perform(post("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(equalBody("10.005")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.totalAmount").value("must have at most 15 digits before the point and 2 after"));
        verifyNoInteractions(expenseService);
    }

    @Test
    void missingRequiredFieldsAreRejected() throws Exception {
        mockMvc.perform(post("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"Dinner\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.totalAmount").exists())
                .andExpect(jsonPath("$.errors.paidByUserId").exists())
                .andExpect(jsonPath("$.errors.splitType").exists())
                .andExpect(jsonPath("$.errors.expenseDate").exists());
        verifyNoInteractions(expenseService);
    }

    @Test
    void nonMemberCreatingExpenseGets403Problem() throws Exception {
        when(expenseService.createExpense(eq(userId), eq(groupId), any(CreateExpenseRequest.class)))
                .thenThrow(new ForbiddenException("You are not a member of this group."));

        mockMvc.perform(post("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(equalBody("100.00")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("You are not a member of this group."));
    }

    @Test
    void nonMemberListingExpensesGets403Problem() throws Exception {
        when(expenseService.listExpenses(userId, groupId))
                .thenThrow(new ForbiddenException("You are not a member of this group."));

        mockMvc.perform(get("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void memberListsExpenses() throws Exception {
        when(expenseService.listExpenses(userId, groupId)).thenReturn(List.of(sampleResponse()));

        mockMvc.perform(get("/api/groups/{g}/expenses", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].description").value("Dinner"))
                .andExpect(jsonPath("$[0].splits.length()").value(3));
    }

    @Test
    void requestWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/groups/{g}/expenses", groupId))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(expenseService);
    }
}
