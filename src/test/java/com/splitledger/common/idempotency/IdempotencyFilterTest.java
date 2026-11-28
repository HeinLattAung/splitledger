package com.splitledger.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.splitledger.expense.ExpenseController;
import com.splitledger.expense.ExpenseService;
import com.splitledger.expense.InvalidExpenseException;
import com.splitledger.expense.dto.CreateExpenseRequest;
import com.splitledger.expense.dto.ExpenseResponse;
import com.splitledger.security.JwtService;
import com.splitledger.security.WebSecurityTestConfig;
import com.splitledger.settlement.SettlementController;
import com.splitledger.settlement.SettlementService;
import com.splitledger.settlement.dto.CreateSettlementRequest;
import com.splitledger.settlement.dto.SettlementResponse;

@WebMvcTest(controllers = {ExpenseController.class, SettlementController.class})
@Import({WebSecurityTestConfig.class, IdempotencyTestConfig.class})
class IdempotencyFilterTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private InMemoryIdempotencyStore store;

    @MockitoBean
    private ExpenseService expenseService;
    @MockitoBean
    private SettlementService settlementService;

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();

    @AfterEach
    void resetStore() {
        store.setDown(false);
        store.clear();
    }

    private String bearer(UUID user) {
        return "Bearer " + jwtService.issueToken(user, user + "@example.com");
    }

    private String expenseJson(String total) {
        return """
                {"description":"Dinner","totalAmount":%s,"expenseDate":"2026-11-28",
                 "paidByUserId":"%s","splitType":"EQUAL"}
                """.formatted(total, alice);
    }

    private MockHttpServletRequestBuilder postExpense(UUID user, String key, String json) {
        MockHttpServletRequestBuilder request = post("/api/groups/{g}/expenses", groupId)
                .header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
        return key == null ? request : request.header(IdempotencyFilter.HEADER, key);
    }

    /** Each call returns a new expense id, so a replay is recognisable by repeating the first id. */
    private void givenServiceCreatesNewExpenseEachCall() {
        when(expenseService.createExpense(any(), eq(groupId), any(CreateExpenseRequest.class)))
                .thenAnswer(inv -> expense(UUID.randomUUID()));
    }

    private ExpenseResponse expense(UUID id) {
        return new ExpenseResponse(id, groupId, "Dinner", new BigDecimal("30.00"), "USD",
                LocalDate.of(2026, 11, 28), new ExpenseResponse.Party(alice, "Alice"), alice, Instant.now(), 0,
                List.of(new ExpenseResponse.Share(alice, "Alice", new BigDecimal("30.00"))));
    }

    // --- header is optional ---

    @Test
    void withoutHeaderEveryRequestRuns() throws Exception {
        givenServiceCreatesNewExpenseEachCall();

        mockMvc.perform(postExpense(alice, null, expenseJson("30.00"))).andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyFilter.REPLAYED_HEADER));
        mockMvc.perform(postExpense(alice, null, expenseJson("30.00"))).andExpect(status().isCreated());

        verify(expenseService, times(2)).createExpense(any(), any(), any());
        assertThat(store.size()).isZero();
    }

    @Test
    void getRequestsIgnoreTheHeader() throws Exception {
        when(expenseService.listExpenses(alice, groupId)).thenReturn(List.of());

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/api/groups/{g}/expenses", groupId)
                            .header(HttpHeaders.AUTHORIZATION, bearer(alice))
                            .header(IdempotencyFilter.HEADER, "same-key"))
                    .andExpect(status().isOk());
        }
        verify(expenseService, times(2)).listExpenses(alice, groupId);
        assertThat(store.size()).isZero();
    }

    // --- replay ---

    @Test
    void retryWithSameKeyAndPayloadReplaysStoredResponseWithoutRunningAgain() throws Exception {
        givenServiceCreatesNewExpenseEachCall();

        MockHttpServletResponse first = mockMvc.perform(postExpense(alice, "key-1", expenseJson("30.00")))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyFilter.REPLAYED_HEADER))
                .andReturn().getResponse();

        mockMvc.perform(postExpense(alice, "key-1", expenseJson("30.00")))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyFilter.REPLAYED_HEADER, "true"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(first.getContentAsString()));

        verify(expenseService, times(1)).createExpense(any(), any(), any());
    }

    @Test
    void reformattedButEquivalentJsonCountsAsTheSamePayload() throws Exception {
        givenServiceCreatesNewExpenseEachCall();
        String reordered = """
                {"splitType":"EQUAL","paidByUserId":"%s","expenseDate":"2026-11-28",
                   "totalAmount":30.00,      "description":"Dinner"}
                """.formatted(alice);

        mockMvc.perform(postExpense(alice, "key-2", expenseJson("30.00"))).andExpect(status().isCreated());
        mockMvc.perform(postExpense(alice, "key-2", reordered))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyFilter.REPLAYED_HEADER, "true"));

        verify(expenseService, times(1)).createExpense(any(), any(), any());
    }

    @Test
    void settlementEndpointIsIdempotentToo() throws Exception {
        when(settlementService.recordSettlement(any(), eq(groupId), any(CreateSettlementRequest.class)))
                .thenAnswer(inv -> new SettlementResponse(UUID.randomUUID(), groupId,
                        new SettlementResponse.Party(bob, "Bob"), new SettlementResponse.Party(alice, "Alice"),
                        new BigDecimal("10.00"), "USD", LocalDate.of(2026, 11, 28), null, alice, Instant.now()));
        String json = """
                {"payerId":"%s","payeeId":"%s","amount":10.00,"settlementDate":"2026-11-28"}
                """.formatted(bob, alice);

        String firstId = null;
        for (int i = 0; i < 3; i++) {
            String body = mockMvc.perform(post("/api/groups/{g}/settlements", groupId)
                            .header(HttpHeaders.AUTHORIZATION, bearer(alice))
                            .header(IdempotencyFilter.HEADER, "settle-1")
                            .contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            String id = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
            if (firstId == null) {
                firstId = id;
            }
            assertThat(id).isEqualTo(firstId);
        }
        verify(settlementService, times(1)).recordSettlement(any(), any(), any());
    }

    // --- conflicts ---

    @Test
    void sameKeyWithDifferentPayloadIs409() throws Exception {
        givenServiceCreatesNewExpenseEachCall();

        mockMvc.perform(postExpense(alice, "key-3", expenseJson("30.00"))).andExpect(status().isCreated());
        mockMvc.perform(postExpense(alice, "key-3", expenseJson("31.00")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Idempotency-Key reused"));

        verify(expenseService, times(1)).createExpense(any(), any(), any());
    }

    @Test
    void sameKeyOnADifferentEndpointIs409() throws Exception {
        givenServiceCreatesNewExpenseEachCall();

        mockMvc.perform(postExpense(alice, "key-4", expenseJson("30.00"))).andExpect(status().isCreated());
        mockMvc.perform(post("/api/groups/{g}/settlements", groupId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice))
                        .header(IdempotencyFilter.HEADER, "key-4")
                        .contentType(MediaType.APPLICATION_JSON).content(expenseJson("30.00")))
                .andExpect(status().isConflict());

        verifyNoInteractions(settlementService);
    }

    @Test
    void concurrentDuplicateWhileFirstIsInFlightIs409AndRunsOnce() throws Exception {
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        when(expenseService.createExpense(any(), eq(groupId), any(CreateExpenseRequest.class))).thenAnswer(inv -> {
            firstStarted.countDown();
            assertThat(releaseFirst.await(5, TimeUnit.SECONDS)).isTrue();
            return expense(UUID.randomUUID());
        });

        CompletableFuture<Integer> first = CompletableFuture.supplyAsync(() -> {
            try {
                return mockMvc.perform(postExpense(alice, "key-5", expenseJson("30.00")))
                        .andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(firstStarted.await(5, TimeUnit.SECONDS)).isTrue();

        mockMvc.perform(postExpense(alice, "key-5", expenseJson("30.00")))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "1"))
                .andExpect(jsonPath("$.title").value("Request in progress"));

        releaseFirst.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(201);

        // Once the first finishes, the retry replays instead of conflicting.
        mockMvc.perform(postExpense(alice, "key-5", expenseJson("30.00")))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyFilter.REPLAYED_HEADER, "true"));
        verify(expenseService, times(1)).createExpense(any(), any(), any());
    }

    // --- failures are not cached ---

    @Test
    void failedRequestReleasesTheKeySoAFixedRetryRuns() throws Exception {
        when(expenseService.createExpense(any(), eq(groupId), any(CreateExpenseRequest.class)))
                .thenThrow(new InvalidExpenseException("paidByUserId must be a member of this group."))
                .thenAnswer(inv -> expense(UUID.randomUUID()));

        mockMvc.perform(postExpense(alice, "key-6", expenseJson("30.00"))).andExpect(status().isBadRequest());
        assertThat(store.size()).isZero();

        mockMvc.perform(postExpense(alice, "key-6", expenseJson("30.00")))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyFilter.REPLAYED_HEADER));
        verify(expenseService, times(2)).createExpense(any(), any(), any());
    }

    @Test
    void validationErrorsAreNotCached() throws Exception {
        mockMvc.perform(postExpense(alice, "key-7", "{\"description\":\"Dinner\"}"))
                .andExpect(status().isBadRequest());
        assertThat(store.size()).isZero();
    }

    // --- scoping and input checks ---

    @Test
    void keysAreScopedPerUser() throws Exception {
        givenServiceCreatesNewExpenseEachCall();

        mockMvc.perform(postExpense(alice, "shared-key", expenseJson("30.00"))).andExpect(status().isCreated());
        mockMvc.perform(postExpense(bob, "shared-key", expenseJson("30.00")))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(IdempotencyFilter.REPLAYED_HEADER));

        verify(expenseService).createExpense(eq(alice), any(), any());
        verify(expenseService).createExpense(eq(bob), any(), any());
    }

    @Test
    void invalidKeyIs400() throws Exception {
        mockMvc.perform(postExpense(alice, "x".repeat(256), expenseJson("30.00")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Invalid Idempotency-Key"));
        mockMvc.perform(postExpense(alice, "has space", expenseJson("30.00")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(expenseService);
    }

    @Test
    void unauthenticatedRequestIsStill401() throws Exception {
        mockMvc.perform(post("/api/groups/{g}/expenses", groupId)
                        .header(IdempotencyFilter.HEADER, "key-8")
                        .contentType(MediaType.APPLICATION_JSON).content(expenseJson("30.00")))
                .andExpect(status().isUnauthorized());
        assertThat(store.size()).isZero();
    }

    @Test
    void storeOutageIs503AndNothingIsWritten() throws Exception {
        store.setDown(true);

        mockMvc.perform(postExpense(alice, "key-9", expenseJson("30.00")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "5"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verify(expenseService, never()).createExpense(any(), any(), any());

        // Requests without the header don't touch the store and keep working.
        givenServiceCreatesNewExpenseEachCall();
        mockMvc.perform(postExpense(alice, null, expenseJson("30.00"))).andExpect(status().isCreated());
    }
}
