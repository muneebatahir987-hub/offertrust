package com.offertrust.service;

import com.offertrust.config.ApiException;
import com.offertrust.domain.*;
import com.offertrust.repo.*;
import com.offertrust.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Consent-based compensation sharing (spec §4B). */
@Service
@RequiredArgsConstructor
public class ConsentService {
    private final ConsentRequestRepository consents;
    private final UserRepository users;
    private final OrganizationRepository orgs;
    private final OfferRepository offers;
    private final OfferLetterRepository letters;
    private final LedgerService ledger;

    @Transactional
    public ConsentView create(User recruiter, CreateConsentRequest r) {
        if (recruiter.getRole() != Role.RECRUITER) throw ApiException.forbidden("Only Recruiters can request consent");
        if (recruiter.isBlacklisted()) throw ApiException.forbidden("Recruiter is blacklisted");
        User candidate = users.findByEmailIgnoreCase(r.candidateEmail().trim())
                .filter(u -> u.getRole() == Role.CANDIDATE)
                .orElseThrow(() -> ApiException.notFound("No Candidate account exists for " + r.candidateEmail()));
        if (consents.existsByRecruiterIdAndCandidateIdAndScopeAndStatus(recruiter.getId(), candidate.getId(), r.scope(), ConsentStatus.PENDING)) {
            throw ApiException.conflict("A pending Consent Request with this scope already exists");
        }
        ConsentRequest c = new ConsentRequest();
        c.setRecruiterId(recruiter.getId());
        c.setCandidateId(candidate.getId());
        c.setScope(r.scope());
        consents.save(c);
        return view(c);
    }

    @Transactional
    public ConsentView respond(User candidate, UUID id, ConsentStatus next) {
        ConsentRequest c = consents.findById(id).orElseThrow(() -> ApiException.notFound("Consent Request not found"));
        if (!c.getCandidateId().equals(candidate.getId())) throw ApiException.forbidden("This Consent Request is not addressed to you");
        ConsentStatus prev = c.getStatus();
        boolean ok = switch (next) {
            case APPROVED, DENIED -> prev == ConsentStatus.PENDING;
            case REVOKED -> prev == ConsentStatus.APPROVED || prev == ConsentStatus.PENDING;
            default -> false;
        };
        if (!ok) throw ApiException.conflict("Cannot change a " + prev + " Consent Request to " + next);
        c.setStatus(next);
        c.setRespondedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        consents.save(c);
        ledger.append(AuditEventType.CONSENT_CHANGED, "ConsentRequest", c.getId(), candidate.getId(),
                Map.of("recruiterId", c.getRecruiterId().toString(), "scope", c.getScope().name(),
                        "from", prev.name(), "to", next.name()));
        return view(c);
    }

    @Transactional(readOnly = true)
    public List<ConsentView> forUser(User u) {
        List<ConsentRequest> list = u.getRole() == Role.CANDIDATE
                ? consents.findByCandidateIdOrderByRequestedAtDesc(u.getId())
                : consents.findByRecruiterIdOrderByRequestedAtDesc(u.getId());
        return list.stream().map(this::view).toList();
    }

    /** Returns only what the Recruiter's active APPROVED Consent Request permits. */
    @Transactional(readOnly = true)
    public CandidateCheck check(User recruiter, String candidateEmail) {
        if (recruiter.getRole() != Role.RECRUITER) throw ApiException.forbidden("Only Recruiters can check Candidates");
        Optional<User> candidate = users.findByEmailIgnoreCase(candidateEmail.trim()).filter(u -> u.getRole() == Role.CANDIDATE);
        if (candidate.isEmpty()) return new CandidateCheck(false, null, null, null, null);
        List<ConsentRequest> approved = consents.findByRecruiterIdAndCandidateIdAndStatus(
                recruiter.getId(), candidate.get().getId(), ConsentStatus.APPROVED);
        if (approved.isEmpty()) return new CandidateCheck(false, null, null, null, null);
        boolean full = approved.stream().anyMatch(c -> c.getScope() == ConsentScope.FULL_COMPENSATION);

        List<Offer> candidateOffers = offers.findByCandidateIdOrderByIssuedAtDesc(candidate.get().getId());
        Map<UUID, OfferLetter> verified = new HashMap<>();
        for (OfferLetter l : letters.findByOfferIdIn(candidateOffers.stream().map(Offer::getId).toList())) {
            if (l.getVerificationStatus() == VerificationStatus.VERIFIED) verified.put(l.getOfferId(), l);
        }
        List<Offer> verifiedOffers = candidateOffers.stream().filter(o -> verified.containsKey(o.getId())).toList();
        if (!full) {
            return new CandidateCheck(true, ConsentScope.EXISTENCE_ONLY, !verifiedOffers.isEmpty(), verifiedOffers.size(), null);
        }
        List<VerifiedOfferView> list = verifiedOffers.stream().map(o -> new VerifiedOfferView(o.getOfferCode(),
                orgs.findById(o.getOrganizationId()).map(Organization::getName).orElse(null), o.getRoleTitle(),
                o.getCtcAmount(), o.getFixedAmount(), o.getVariableAmount(), o.getCurrency(), o.getCandidateStatus(),
                verified.get(o.getId()).getVerifiedAt())).toList();
        return new CandidateCheck(true, ConsentScope.FULL_COMPENSATION, !list.isEmpty(), list.size(), list);
    }

    private ConsentView view(ConsentRequest c) {
        User r = users.findById(c.getRecruiterId()).orElse(null);
        User cand = users.findById(c.getCandidateId()).orElse(null);
        String orgName = r == null || r.getOrganizationId() == null ? null
                : orgs.findById(r.getOrganizationId()).map(Organization::getName).orElse(null);
        return new ConsentView(c.getId(), c.getRecruiterId(), r == null ? null : r.getFullName(),
                r == null ? null : r.getEmail(), orgName, c.getCandidateId(),
                cand == null ? null : cand.getFullName(), cand == null ? null : cand.getEmail(),
                c.getScope(), c.getStatus(), c.getRequestedAt(), c.getRespondedAt());
    }
}
