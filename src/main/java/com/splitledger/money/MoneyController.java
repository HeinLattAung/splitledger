package com.splitledger.money;

import java.time.Instant;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.money.dto.MoneySummary;
import com.splitledger.money.dto.TransactionPage;
import com.splitledger.money.dto.TransactionRequest;
import com.splitledger.money.dto.TransactionResponse;
import com.splitledger.security.AuthenticatedUser;

import jakarta.validation.Valid;

/** The signed-in user's personal income and expenses. */
@RestController
@RequestMapping("/api/me/transactions")
public class MoneyController {

    private final MoneyService moneyService;

    public MoneyController(MoneyService moneyService) {
        this.moneyService = moneyService;
    }

    /**
     * Newest first, optionally filtered. {@code from} is inclusive and {@code to} exclusive (ISO-8601 instants);
     * {@code q} searches notes. {@code limit} 1–100 (default 30); pass {@code nextBefore} as {@code before}
     * for older entries.
     */
    @GetMapping
    public TransactionPage list(@AuthenticationPrincipal AuthenticatedUser caller,
                                @RequestParam(required = false) TransactionType type,
                                @RequestParam(required = false) TransactionCategory category,
                                @RequestParam(required = false) Instant from,
                                @RequestParam(required = false) Instant to,
                                @RequestParam(required = false) String q,
                                @RequestParam(required = false) Integer limit,
                                @RequestParam(required = false) UUID before) {
        return moneyService.list(new TransactionFilter(caller.id(), type, category, from, to, q), limit, before);
    }

    /** Income, expenses and net for the period, by category, plus the all-time balance. */
    @GetMapping("/summary")
    public MoneySummary summary(@AuthenticationPrincipal AuthenticatedUser caller,
                                @RequestParam(required = false) Instant from,
                                @RequestParam(required = false) Instant to) {
        return moneyService.summary(caller.id(), from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse create(@AuthenticationPrincipal AuthenticatedUser caller,
                                      @Valid @RequestBody TransactionRequest request) {
        return moneyService.create(caller.id(), request);
    }

    @PutMapping("/{transactionId}")
    public TransactionResponse update(@AuthenticationPrincipal AuthenticatedUser caller,
                                      @PathVariable UUID transactionId,
                                      @Valid @RequestBody TransactionRequest request) {
        return moneyService.update(caller.id(), transactionId, request);
    }

    @DeleteMapping("/{transactionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser caller, @PathVariable UUID transactionId) {
        moneyService.delete(caller.id(), transactionId);
    }
}
