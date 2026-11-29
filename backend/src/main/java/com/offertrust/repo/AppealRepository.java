package com.offertrust.repo;

import com.offertrust.domain.Appeal;
import com.offertrust.domain.AppealStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AppealRepository extends JpaRepository<Appeal, UUID> {
    List<Appeal> findAllByOrderByCreatedAtDesc();

    List<Appeal> findByAppellantIdOrderByCreatedAtDesc(UUID appellantId);

    boolean existsByBlacklistEntryIdAndStatus(UUID blacklistEntryId, AppealStatus status);
}
