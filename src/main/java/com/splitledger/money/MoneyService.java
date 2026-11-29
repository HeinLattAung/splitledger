package com.splitledger.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.money.PersonalTransactionRepository.CategoryTotalRow;
import com.splitledger.money.dto.MoneySummary;
import com.splitledger.money.dto.TransactionPage;
import com.splitledger.money.dto.TransactionRequest;
import com.splitledger.money.dto.TransactionResponse;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

/**
 * The personal money manager: each user's own income and expenses. Entries are private to their
 * owner; any other user gets the same 404 as for an id that doesn't exist.
 */
@Service
public class MoneyService {

    static final int DEFAULT_LIMIT = 30;
    static final int MAX_LIMIT = 100;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));
    // Postgres' timestamptz range comfortably covers these, so "all time" is one query shape.
    private static final Instant BEGINNING = Instant.parse("1900-01-01T00:00:00Z");
    private static final Instant END = Instant.parse("9999-01-01T00:00:00Z");

    private final PersonalTransactionRepository transactions;
    private final UserRepository users;

    public MoneyService(PersonalTransactionRepository transactions, UserRepository users) {
        this.transactions = transactions;
        this.users = users;
    }

    @Transactional
    public TransactionResponse create(UUID userId, TransactionRequest request) {
        User user = users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user no longer exists."));
        PersonalTransaction transaction = new PersonalTransaction(user, user.getDefaultCurrency());
        apply(transaction, request);
        return TransactionResponse.from(transactions.saveAndFlush(transaction));
    }

    @Transactional
    public TransactionResponse update(UUID userId, UUID transactionId, TransactionRequest request) {
        PersonalTransaction transaction = find(userId, transactionId);
        apply(transaction, request);
        return TransactionResponse.from(transactions.saveAndFlush(transaction));
    }

    @Transactional
    public void delete(UUID userId, UUID transactionId) {
        transactions.delete(find(userId, transactionId));
    }

    @Transactional(readOnly = true)
    public TransactionPage list(TransactionFilter filter, Integer limit, UUID before) {
        int pageSize = limit == null ? DEFAULT_LIMIT : Math.clamp(limit, 1, MAX_LIMIT);
        PersonalTransaction cursor = before == null ? null : find(filter.userId(), before);
        // Fetch one extra row to know whether an older page exists.
        List<PersonalTransaction> rows = transactions.findBy(filter.toSpecification(cursor),
                q -> q.sortBy(NEWEST_FIRST).limit(pageSize + 1).all());

        boolean hasMore = rows.size() > pageSize;
        List<PersonalTransaction> page = hasMore ? rows.subList(0, pageSize) : rows;
        return new TransactionPage(page.stream().map(TransactionResponse::from).toList(),
                hasMore ? page.getLast().getId() : null);
    }

    /** Totals in the user's default currency for [from, to) (null = unbounded), plus the all-time balance. */
    @Transactional(readOnly = true)
    public MoneySummary summary(UUID userId, Instant from, Instant to) {
        String currency = users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user no longer exists."))
                .getDefaultCurrency();
        List<CategoryTotalRow> period = transactions.totalsByCategory(userId, currency,
                from == null ? BEGINNING : from, to == null ? END : to);
        List<CategoryTotalRow> allTime = transactions.totalsByCategory(userId, currency, BEGINNING, END);

        BigDecimal income = sum(period, TransactionType.INCOME);
        BigDecimal expense = sum(period, TransactionType.EXPENSE);
        BigDecimal balance = sum(allTime, TransactionType.INCOME).subtract(sum(allTime, TransactionType.EXPENSE));
        List<MoneySummary.CategoryTotal> categories = period.stream()
                .map(r -> new MoneySummary.CategoryTotal(r.getType(), r.getCategory(), money(r.getAmount()), r.getCount()))
                .sorted(Comparator.comparing(MoneySummary.CategoryTotal::amount).reversed())
                .toList();
        long count = period.stream().mapToLong(CategoryTotalRow::getCount).sum();
        return new MoneySummary(currency, from, to, income, expense, income.subtract(expense), balance, count, categories);
    }

    private PersonalTransaction find(UUID userId, UUID transactionId) {
        return transactions.findByIdAndUserId(transactionId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found."));
    }

    private static void apply(PersonalTransaction transaction, TransactionRequest request) {
        if (!request.category().allows(request.type())) {
            throw new InvalidTransactionException("Category " + request.category() + " can't be used for "
                    + request.type().name().toLowerCase() + ".");
        }
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        transaction.update(request.type(), request.amount().setScale(2, RoundingMode.UNNECESSARY),
                request.category(), note, request.occurredAt());
    }

    private static BigDecimal sum(List<CategoryTotalRow> rows, TransactionType type) {
        return money(rows.stream().filter(r -> r.getType() == type)
                .map(CategoryTotalRow::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
