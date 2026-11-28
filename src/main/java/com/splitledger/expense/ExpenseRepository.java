package com.splitledger.expense;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {

    /** Newest first, with payer, creator and splits (and their users) loaded in one query. */
    @EntityGraph(attributePaths = {"paidBy", "createdBy", "splits", "splits.user"})
    List<Expense> findByGroupIdOrderByExpenseDateDescCreatedAtDesc(UUID groupId);
}
