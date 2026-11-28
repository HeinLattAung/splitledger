package com.splitledger.balance;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.splitledger.expense.Expense;

/**
 * Read-only aggregate queries for balances. Each sum is computed in the database,
 * so balances cost four small GROUP BY queries however many expenses a group has.
 */
public interface BalanceQueryRepository extends Repository<Expense, UUID> {

    /** Total each user has paid for the group's expenses. */
    @Query("""
            select new com.splitledger.balance.UserAmount(e.paidBy.id, sum(e.amount))
            from Expense e
            where e.group.id = :groupId
            group by e.paidBy.id
            """)
    List<UserAmount> sumExpensesPaid(@Param("groupId") UUID groupId);

    /** Total each user owes across the group's expense splits. */
    @Query("""
            select new com.splitledger.balance.UserAmount(s.user.id, sum(s.amount))
            from ExpenseSplit s
            where s.expense.group.id = :groupId
            group by s.user.id
            """)
    List<UserAmount> sumSharesOwed(@Param("groupId") UUID groupId);

    /** Total each user has paid out in settlements. */
    @Query("""
            select new com.splitledger.balance.UserAmount(st.payer.id, sum(st.amount))
            from Settlement st
            where st.group.id = :groupId
            group by st.payer.id
            """)
    List<UserAmount> sumSettlementsPaid(@Param("groupId") UUID groupId);

    /** Total each user has received in settlements. */
    @Query("""
            select new com.splitledger.balance.UserAmount(st.payee.id, sum(st.amount))
            from Settlement st
            where st.group.id = :groupId
            group by st.payee.id
            """)
    List<UserAmount> sumSettlementsReceived(@Param("groupId") UUID groupId);
}
