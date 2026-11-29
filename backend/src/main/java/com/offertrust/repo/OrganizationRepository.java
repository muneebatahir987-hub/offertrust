package com.offertrust.repo;

import com.offertrust.domain.Organization;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationRepository extends JpaRepository<Organization, UUID> {
    Optional<Organization> findByDomainIgnoreCase(String domain);

    List<Organization> findAllByOrderByNameAsc();
}
