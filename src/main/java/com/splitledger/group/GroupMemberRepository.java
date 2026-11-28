package com.splitledger.group;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMemberRepository extends JpaRepository<GroupMember, UUID> {

    List<GroupMember> findByGroupId(UUID groupId);

    List<GroupMember> findByUserId(UUID userId);

    Optional<GroupMember> findByGroupIdAndUserId(UUID groupId, UUID userId);

    boolean existsByGroupIdAndUserId(UUID groupId, UUID userId);

    long countByGroupId(UUID groupId);

    /** The user's memberships with their groups loaded, newest group first. */
    @Query("""
            select gm from GroupMember gm
            join fetch gm.group g
            where gm.user.id = :userId
            order by g.createdAt desc
            """)
    List<GroupMember> findWithGroupByUserId(@Param("userId") UUID userId);

    /** A group's members with their users loaded, in the order they joined. */
    @Query("""
            select gm from GroupMember gm
            join fetch gm.user
            where gm.group.id = :groupId
            order by gm.joinedAt asc
            """)
    List<GroupMember> findWithUserByGroupId(@Param("groupId") UUID groupId);
}
