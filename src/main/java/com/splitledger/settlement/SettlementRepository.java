package com.splitledger.settlement;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementRepository extends JpaRepository<Settlement, UUID> {

    /** Newest first, with payer, payee and creator loaded in the same query. */
    @EntityGraph(attributePaths = {"payer", "payee", "createdBy"})
    List<Settlement> findByGroupIdOrderBySettlementDateDescCreatedAtDesc(UUID groupId);
}
