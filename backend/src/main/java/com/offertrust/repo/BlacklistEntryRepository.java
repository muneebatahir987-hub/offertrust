package com.offertrust.repo;

import com.offertrust.domain.BlacklistEntry;
import com.offertrust.domain.BlacklistTargetType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface BlacklistEntryRepository extends JpaRepository<BlacklistEntry, UUID> {
    List<BlacklistEntry> findAllByOrderByCreatedAtDesc();

    boolean existsByTargetTypeAndTargetIdAndActiveTrue(BlacklistTargetType targetType, UUID targetId);

    List<BlacklistEntry> findByTargetIdInOrderByCreatedAtDesc(Collection<UUID> targetIds);
}
