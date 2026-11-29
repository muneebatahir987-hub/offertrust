package com.offertrust.repo;

import com.offertrust.domain.OfferLetter;
import com.offertrust.domain.VerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OfferLetterRepository extends JpaRepository<OfferLetter, UUID> {
    Optional<OfferLetter> findFirstByOfferIdOrderByUploadedAtDesc(UUID offerId);

    List<OfferLetter> findByOfferIdIn(Collection<UUID> offerIds);

    Optional<OfferLetter> findFirstBySha256HashOrderByUploadedAtAsc(String sha256Hash);

    List<OfferLetter> findByVerificationStatus(VerificationStatus status);

    @Query("select l from OfferLetter l, Offer o where l.offerId = o.id and o.organizationId = :orgId and l.verificationStatus = :status order by l.uploadedAt desc")
    List<OfferLetter> findByOrganizationAndStatus(@Param("orgId") UUID orgId, @Param("status") VerificationStatus status);

    @Query("select l from OfferLetter l, Offer o where l.offerId = o.id and l.verificationStatus = com.offertrust.domain.VerificationStatus.PENDING_VERIFICATION and o.expiresAt is not null and o.expiresAt < :now")
    List<OfferLetter> findPendingExpired(@Param("now") Instant now);
}
