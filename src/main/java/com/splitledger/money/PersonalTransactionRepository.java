package com.splitledger.money;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonalTransactionRepository
        extends JpaRepository<PersonalTransaction, UUID>, JpaSpecificationExecutor<PersonalTransaction> {

    Optional<PersonalTransaction> findByIdAndUserId(UUID id, UUID userId);

    /** One row per type and category: the total and how many entries, in [from, to). */
    @Query("""
            select t.type as type, t.category as category, sum(t.amount) as amount, count(t) as count
            from PersonalTransaction t
            where t.user.id = :userId and t.currency = :currency
              and t.occurredAt >= :from and t.occurredAt < :to
            group by t.type, t.category
            """)
    List<CategoryTotalRow> totalsByCategory(@Param("userId") UUID userId, @Param("currency") String currency,
                                            @Param("from") Instant from, @Param("to") Instant to);

    interface CategoryTotalRow {
        TransactionType getType();

        TransactionCategory getCategory();

        BigDecimal getAmount();

        long getCount();
    }
}
