package com.offertrust.repo;

import com.offertrust.domain.ConsentRequest;
import com.offertrust.domain.ConsentScope;
import com.offertrust.domain.ConsentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ConsentRequestRepository extends JpaRepository<ConsentRequest, UUID> {
    List<ConsentRequest> findByCandidateIdOrderByRequestedAtDesc(UUID candidateId);

    List<ConsentRequest> findByRecruiterIdOrderByRequestedAtDesc(UUID recruiterId);

    List<ConsentRequest> findByRecruiterIdAndCandidateIdAndStatus(UUID recruiterId, UUID candidateId, ConsentStatus status);

    boolean existsByRecruiterIdAndCandidateIdAndScopeAndStatus(UUID recruiterId, UUID candidateId, ConsentScope scope, ConsentStatus status);
}
