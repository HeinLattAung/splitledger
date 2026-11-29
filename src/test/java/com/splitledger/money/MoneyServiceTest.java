package com.splitledger.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.money.PersonalTransactionRepository.CategoryTotalRow;
import com.splitledger.money.dto.MoneySummary;
import com.splitledger.money.dto.TransactionRequest;
import com.splitledger.money.dto.TransactionResponse;
import com.splitledger.user.User;
import com.splitledger.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class MoneyServiceTest {

    private static final Instant WHEN = Instant.parse("2026-11-10T12:00:00Z");

    @Mock
    private PersonalTransactionRepository transactions;
    @Mock
    private UserRepository users;
    @InjectMocks
    private MoneyService moneyService;

    private User hein;

    @BeforeEach
    void setUp() {
        hein = new User("hein@example.com", "Hein", "hash", "EUR");
        ReflectionTestUtils.setField(hein, "id", UUID.randomUUID());
    }

    private static TransactionRequest request(TransactionType type, String amount, TransactionCategory category,
                                              String note) {
        return new TransactionRequest(type, new BigDecimal(amount), category, note, WHEN);
    }

    private static CategoryTotalRow row(TransactionType type, TransactionCategory category, String amount, long count) {
        return new CategoryTotalRow() {
            public TransactionType getType() { return type; }
            public TransactionCategory getCategory() { return category; }
            public BigDecimal getAmount() { return new BigDecimal(amount); }
            public long getCount() { return count; }
        };
    }

    @Test
    void createUsesTheOwnersCurrencyAndTidiesTheNote() {
        when(users.findById(hein.getId())).thenReturn(Optional.of(hein));
        when(transactions.saveAndFlush(any(PersonalTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse created = moneyService.create(hein.getId(),
                request(TransactionType.EXPENSE, "12.5", TransactionCategory.FOOD, "  Lunch  "));

        assertThat(created.currency()).isEqualTo("EUR");
        assertThat(created.amount()).isEqualByComparingTo("12.50").hasScaleOf(2);
        assertThat(created.note()).isEqualTo("Lunch");
        assertThat(created.occurredAt()).isEqualTo(WHEN);
    }

    @Test
    void aBlankNoteIsStoredAsNoNote() {
        when(users.findById(hein.getId())).thenReturn(Optional.of(hein));
        when(transactions.saveAndFlush(any(PersonalTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        moneyService.create(hein.getId(), request(TransactionType.INCOME, "100", TransactionCategory.SALARY, "   "));

        ArgumentCaptor<PersonalTransaction> saved = ArgumentCaptor.forClass(PersonalTransaction.class);
        verify(transactions).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getNote()).isNull();
    }

    @Test
    void aCategoryMustFitTheType() {
        when(users.findById(hein.getId())).thenReturn(Optional.of(hein));

        assertThatThrownBy(() -> moneyService.create(hein.getId(),
                request(TransactionType.INCOME, "10", TransactionCategory.FOOD, null)))
                .isInstanceOf(InvalidTransactionException.class);
        verify(transactions, never()).saveAndFlush(any());
    }

    @Test
    void otherIsAllowedForBothTypes() {
        assertThat(TransactionCategory.OTHER.allows(TransactionType.INCOME)).isTrue();
        assertThat(TransactionCategory.OTHER.allows(TransactionType.EXPENSE)).isTrue();
        assertThat(TransactionCategory.SALARY.allows(TransactionType.EXPENSE)).isFalse();
    }

    @Test
    void someoneElsesEntryIsNotFound() {
        UUID id = UUID.randomUUID();
        when(transactions.findByIdAndUserId(id, hein.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> moneyService.delete(hein.getId(), id)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> moneyService.update(hein.getId(), id,
                request(TransactionType.EXPENSE, "1", TransactionCategory.FOOD, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void summaryAddsUpThePeriodAndTheAllTimeBalance() {
        Instant from = Instant.parse("2026-11-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-01T00:00:00Z");
        when(users.findById(hein.getId())).thenReturn(Optional.of(hein));
        when(transactions.totalsByCategory(eq(hein.getId()), eq("EUR"), eq(from), eq(to))).thenReturn(List.of(
                row(TransactionType.EXPENSE, TransactionCategory.FOOD, "57.7500", 2),
                row(TransactionType.INCOME, TransactionCategory.SALARY, "2500.0000", 1),
                row(TransactionType.EXPENSE, TransactionCategory.HOUSING, "820.0000", 1)));
        when(transactions.totalsByCategory(eq(hein.getId()), eq("EUR"), eq(Instant.parse("1900-01-01T00:00:00Z")),
                eq(Instant.parse("9999-01-01T00:00:00Z")))).thenReturn(List.of(
                row(TransactionType.INCOME, TransactionCategory.SALARY, "5000.0000", 2),
                row(TransactionType.EXPENSE, TransactionCategory.HOUSING, "1640.0000", 2)));

        MoneySummary summary = moneyService.summary(hein.getId(), from, to);

        assertThat(summary.currency()).isEqualTo("EUR");
        assertThat(summary.income()).isEqualByComparingTo("2500.00");
        assertThat(summary.expense()).isEqualByComparingTo("877.75");
        assertThat(summary.net()).isEqualByComparingTo("1622.25");
        assertThat(summary.balance()).isEqualByComparingTo("3360.00");
        assertThat(summary.count()).isEqualTo(4);
        assertThat(summary.categories()).extracting(MoneySummary.CategoryTotal::category)
                .containsExactly(TransactionCategory.SALARY, TransactionCategory.HOUSING, TransactionCategory.FOOD);
    }

    @Test
    void searchTextIsEscapedForLike() {
        assertThat(TransactionFilter.escapeLike("50% off_now\\")).isEqualTo("50\\% off\\_now\\\\");
    }
}
