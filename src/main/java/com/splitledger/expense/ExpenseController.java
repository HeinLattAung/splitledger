package com.splitledger.expense;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.expense.dto.CreateExpenseRequest;
import com.splitledger.expense.dto.ExpenseResponse;
import com.splitledger.expense.dto.UpdateExpenseRequest;
import com.splitledger.security.AuthenticatedUser;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/groups/{groupId}/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse createExpense(@AuthenticationPrincipal AuthenticatedUser caller,
                                         @PathVariable UUID groupId,
                                         @Valid @RequestBody CreateExpenseRequest request) {
        return expenseService.createExpense(caller.id(), groupId, request);
    }

    @GetMapping
    public List<ExpenseResponse> listExpenses(@AuthenticationPrincipal AuthenticatedUser caller,
                                              @PathVariable UUID groupId) {
        return expenseService.listExpenses(caller.id(), groupId);
    }

    /** Replace an expense; send the {@code version} you last saw (409 if it changed since). */
    @PutMapping("/{expenseId}")
    public ExpenseResponse updateExpense(@AuthenticationPrincipal AuthenticatedUser caller,
                                         @PathVariable UUID groupId,
                                         @PathVariable UUID expenseId,
                                         @Valid @RequestBody UpdateExpenseRequest request) {
        return expenseService.updateExpense(caller.id(), groupId, expenseId, request);
    }

    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExpense(@AuthenticationPrincipal AuthenticatedUser caller,
                              @PathVariable UUID groupId,
                              @PathVariable UUID expenseId) {
        expenseService.deleteExpense(caller.id(), groupId, expenseId);
    }
}
