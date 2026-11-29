package com.offertrust.repo;

import com.offertrust.domain.AuditEntry;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditEntryRepository extends JpaRepository<AuditEntry, UUID> {
    Optional<AuditEntry> findTopByOrderBySequenceNumberDesc();

    List<AuditEntry> findAllByOrderBySequenceNumberAsc();

    List<AuditEntry> findAllByOrderBySequenceNumberDesc(Pageable pageable);

    List<AuditEntry> findByEntityIdInOrderBySequenceNumberAsc(Collection<UUID> entityIds);
}
