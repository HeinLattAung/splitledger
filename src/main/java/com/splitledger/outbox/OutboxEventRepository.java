package com.splitledger.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Locks up to {@code limit} of the oldest PENDING rows for the current transaction.
     * {@code SKIP LOCKED} makes rows already locked by another poller invisible instead of
     * blocking on them, so concurrent pollers each get a disjoint batch. Must be called inside
     * a transaction; the locks are held until it commits.
     */
    @Query(value = """
            SELECT * FROM outbox_events
            WHERE status = 'PENDING'
            ORDER BY created_at, id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> claimPendingBatch(@Param("limit") int limit);

    List<OutboxEvent> findByAggregateTypeAndAggregateId(String aggregateType, UUID aggregateId);

    /** A group's newest events first (first page of its activity feed). */
    @Query("""
            select e from OutboxEvent e
            where e.groupId = :groupId
            order by e.createdAt desc, e.id desc
            """)
    List<OutboxEvent> findGroupActivity(@Param("groupId") UUID groupId, Limit limit);

    /**
     * The next page: events strictly older than the cursor event. Comparing (created_at, id)
     * instead of an offset keeps pages stable while new events arrive.
     */
    @Query("""
            select e from OutboxEvent e
            where e.groupId = :groupId
              and (e.createdAt < :createdAt or (e.createdAt = :createdAt and e.id < :id))
            order by e.createdAt desc, e.id desc
            """)
    List<OutboxEvent> findGroupActivityBefore(@Param("groupId") UUID groupId,
                                              @Param("createdAt") Instant createdAt,
                                              @Param("id") UUID id,
                                              Limit limit);
}
