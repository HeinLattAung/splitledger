package com.splitledger.invite;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupInviteRepository extends JpaRepository<GroupInvite, UUID> {

    @EntityGraph(attributePaths = {"group", "createdBy"})
    Optional<GroupInvite> findByCodeHash(String codeHash);
}
