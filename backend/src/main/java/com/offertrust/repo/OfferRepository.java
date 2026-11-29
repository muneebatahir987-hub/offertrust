package com.offertrust.repo;

import com.offertrust.domain.Offer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OfferRepository extends JpaRepository<Offer, UUID> {
    Optional<Offer> findByOfferCodeIgnoreCase(String offerCode);

    boolean existsByOfferCode(String offerCode);

    List<Offer> findByCandidateIdOrderByIssuedAtDesc(UUID candidateId);

    List<Offer> findByOrganizationIdOrderByIssuedAtDesc(UUID organizationId);

    List<Offer> findByCandidateIdAndOrganizationIdAndRoleTitleIgnoreCase(UUID candidateId, UUID organizationId, String roleTitle);
}
