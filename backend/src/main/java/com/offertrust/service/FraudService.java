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

/** Fraud Reports, Blacklist Entries and Appeals (spec §4D). */
@Service
@RequiredArgsConstructor
public class FraudService {
    private final FraudReportRepository reports;
    private final BlacklistEntryRepository blacklist;
    private final AppealRepository appeals;
    private final UserRepository users;
    private final OrganizationRepository orgs;
    private final OfferRepository offers;
    private final OfferLetterRepository letters;
    private final LedgerService ledger;

    // ------------------------------------------------------------------ Fraud Reports

    @Transactional
    public FraudReportView file(User reporter, CreateFraudReportRequest r) {
        UUID targetId = r.targetId() != null ? r.targetId() : resolveReference(r.targetType(), r.targetReference());
        if (targetId == null || targetLabel(r.targetType(), targetId) == null) {
            throw ApiException.notFound("Fraud Report target not found");
        }
        FraudReport f = new FraudReport();
        f.setReporterId(reporter.getId());
        f.setTargetType(r.targetType());
        f.setTargetId(targetId);
        f.setReason(r.reason().trim());
        f.setEvidenceText(r.evidenceText() == null ? null : r.evidenceText().trim());
        return view(reports.save(f));
    }

    @Transactional(readOnly = true)
    public List<FraudReportView> list(User u) {
        List<FraudReport> list = u.getRole() == Role.COORDINATOR
                ? reports.findAllByOrderByCreatedAtDesc()
                : reports.findByReporterIdOrderByCreatedAtDesc(u.getId());
        return list.stream().map(this::view).toList();
    }

    @Transactional
    public FraudReportView review(User coordinator, UUID id, ReviewFraudReportRequest r) {
        requireCoordinator(coordinator);
        FraudReport f = reports.findById(id).orElseThrow(() -> ApiException.notFound("Fraud Report not found"));
        FraudReportStatus prev = f.getStatus();
        boolean ok = switch (r.status()) {
            case UNDER_REVIEW -> prev == FraudReportStatus.OPEN;
            case CONFIRMED_FRAUD, DISMISSED -> prev == FraudReportStatus.OPEN || prev == FraudReportStatus.UNDER_REVIEW;
            default -> false;
        };
        if (!ok) throw ApiException.conflict("Cannot move a " + prev + " Fraud Report to " + r.status());
        f.setStatus(r.status());
        f.setDecisionReason(r.decisionReason().trim());
        f.setReviewedByCoordinatorId(coordinator.getId());
        f.setReviewedAt(now());
        reports.save(f);

        if (r.status() == FraudReportStatus.CONFIRMED_FRAUD) {
            // A confirmed fraud on an Offer / Offer Letter also rejects the letter
            letterFor(f).ifPresent(l -> {
                if (l.getVerificationStatus() != VerificationStatus.REJECTED) {
                    l.setVerificationStatus(VerificationStatus.REJECTED);
                    l.setRejectionReason("Confirmed fraud: " + f.getDecisionReason());
                    letters.save(l);
                }
            });
            ledger.append(AuditEventType.FRAUD_CONFIRMED, "FraudReport", f.getId(), coordinator.getId(),
                    Map.of("targetType", f.getTargetType().name(), "targetId", f.getTargetId().toString(),
                            "decisionReason", f.getDecisionReason()));
        }
        return view(f);
    }

    // ------------------------------------------------------------------ Blacklist

    @Transactional
    public BlacklistView createBlacklist(User coordinator, CreateBlacklistRequest r) {
        requireCoordinator(coordinator);
        FraudReport f = reports.findById(r.fraudReportId()).orElseThrow(() -> ApiException.notFound("Fraud Report not found"));
        if (f.getStatus() != FraudReportStatus.CONFIRMED_FRAUD) {
            throw ApiException.conflict("Only a CONFIRMED_FRAUD Fraud Report can create a Blacklist Entry");
        }
        BlacklistTargetType type;
        UUID targetId;
        switch (f.getTargetType()) {
            case CANDIDATE -> { type = BlacklistTargetType.CANDIDATE; targetId = f.getTargetId(); }
            case RECRUITER -> { type = BlacklistTargetType.RECRUITER; targetId = f.getTargetId(); }
            case ORGANIZATION -> { type = BlacklistTargetType.ORGANIZATION; targetId = f.getTargetId(); }
            default -> {
                Offer o = offerFor(f).orElseThrow(() -> ApiException.notFound("Reported Offer no longer exists"));
                type = r.targetType() == null ? BlacklistTargetType.ORGANIZATION : r.targetType();
                targetId = switch (type) {
                    case CANDIDATE -> o.getCandidateId();
                    case ORGANIZATION -> o.getOrganizationId();
                    case RECRUITER -> Optional.ofNullable(o.getIssuedByRecruiterId())
                            .orElseThrow(() -> ApiException.badRequest("This Offer was not issued by a Recruiter"));
                };
            }
        }
        if (r.targetType() != null && r.targetType() != type) {
            throw ApiException.badRequest("Fraud Report targets a " + type + ", not a " + r.targetType());
        }
        if (blacklist.existsByTargetTypeAndTargetIdAndActiveTrue(type, targetId)) {
            throw ApiException.conflict("Target already has an active Blacklist Entry");
        }
        setBlacklisted(type, targetId, true);

        BlacklistEntry b = new BlacklistEntry();
        b.setTargetType(type);
        b.setTargetId(targetId);
        b.setFraudReportId(f.getId());
        b.setReason(r.reason().trim());
        b.setCreatedByCoordinatorId(coordinator.getId());
        blacklist.save(b);
        ledger.append(AuditEventType.BLACKLIST_CREATED, "BlacklistEntry", b.getId(), coordinator.getId(),
                Map.of("targetType", type.name(), "targetId", targetId.toString(),
                        "fraudReportId", f.getId().toString(), "reason", b.getReason()));
        return view(b);
    }

    @Transactional(readOnly = true)
    public List<BlacklistView> listBlacklist(User u) {
        if (u.getRole() == Role.COORDINATOR) return blacklist.findAllByOrderByCreatedAtDesc().stream().map(this::view).toList();
        List<UUID> ids = new ArrayList<>(List.of(u.getId()));
        if (u.getOrganizationId() != null) ids.add(u.getOrganizationId());
        return blacklist.findByTargetIdInOrderByCreatedAtDesc(ids).stream().map(this::view).toList();
    }

    // ------------------------------------------------------------------ Appeals

    @Transactional
    public AppealView appeal(User appellant, CreateAppealRequest r) {
        BlacklistEntry b = blacklist.findById(r.blacklistEntryId())
                .orElseThrow(() -> ApiException.notFound("Blacklist Entry not found"));
        if (!b.isActive()) throw ApiException.conflict("This Blacklist Entry is no longer active");
        boolean subject = switch (b.getTargetType()) {
            case CANDIDATE, RECRUITER -> b.getTargetId().equals(appellant.getId());
            case ORGANIZATION -> b.getTargetId().equals(appellant.getOrganizationId());
        };
        if (!subject) throw ApiException.forbidden("Only the blacklisted entity can appeal this Blacklist Entry");
        if (appeals.existsByBlacklistEntryIdAndStatus(b.getId(), AppealStatus.PENDING)) {
            throw ApiException.conflict("An Appeal for this Blacklist Entry is already pending");
        }
        Appeal a = new Appeal();
        a.setBlacklistEntryId(b.getId());
        a.setAppellantId(appellant.getId());
        a.setExplanation(r.explanation().trim());
        return view(appeals.save(a));
    }

    @Transactional(readOnly = true)
    public List<AppealView> listAppeals(User u) {
        List<Appeal> list = u.getRole() == Role.COORDINATOR
                ? appeals.findAllByOrderByCreatedAtDesc()
                : appeals.findByAppellantIdOrderByCreatedAtDesc(u.getId());
        return list.stream().map(this::view).toList();
    }

    @Transactional
    public AppealView resolve(User coordinator, UUID id, ResolveAppealRequest r) {
        requireCoordinator(coordinator);
        if (r.status() == AppealStatus.PENDING) throw ApiException.badRequest("Resolution must be UPHELD or OVERTURNED");
        Appeal a = appeals.findById(id).orElseThrow(() -> ApiException.notFound("Appeal not found"));
        if (a.getStatus() != AppealStatus.PENDING) throw ApiException.conflict("Appeal is already " + a.getStatus());
        a.setStatus(r.status());
        a.setDecisionReason(r.decisionReason().trim());
        a.setResolvedByCoordinatorId(coordinator.getId());
        a.setResolvedAt(now());
        appeals.save(a);

        BlacklistEntry b = blacklist.findById(a.getBlacklistEntryId()).orElseThrow();
        if (r.status() == AppealStatus.OVERTURNED) {
            b.setActive(false);
            blacklist.save(b);
            if (!blacklist.existsByTargetTypeAndTargetIdAndActiveTrue(b.getTargetType(), b.getTargetId())) {
                setBlacklisted(b.getTargetType(), b.getTargetId(), false);
            }
        }
        ledger.append(AuditEventType.APPEAL_RESOLVED, "Appeal", a.getId(), coordinator.getId(),
                Map.of("blacklistEntryId", b.getId().toString(), "status", a.getStatus().name(),
                        "decisionReason", a.getDecisionReason()));
        return view(a);
    }

    // ------------------------------------------------------------------ helpers

    private void requireCoordinator(User u) {
        if (u.getRole() != Role.COORDINATOR) throw ApiException.forbidden("Only Coordinators can perform this action");
    }

    private void setBlacklisted(BlacklistTargetType type, UUID id, boolean value) {
        if (type == BlacklistTargetType.ORGANIZATION) {
            Organization o = orgs.findById(id).orElseThrow(() -> ApiException.notFound("Organization not found"));
            o.setBlacklisted(value);
            orgs.save(o);
        } else {
            User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User not found"));
            Role expected = type == BlacklistTargetType.CANDIDATE ? Role.CANDIDATE : Role.RECRUITER;
            if (u.getRole() != expected) throw ApiException.badRequest("Target user is not a " + expected);
            u.setBlacklisted(value);
            users.save(u);
        }
    }

    private UUID resolveReference(FraudTargetType type, String ref) {
        if (ref == null || ref.isBlank()) throw ApiException.badRequest("Provide targetId or targetReference");
        String v = ref.trim();
        try {
            return UUID.fromString(v);
        } catch (IllegalArgumentException ignored) {
            // not a UUID: resolve as offer code / email / domain
        }
        return switch (type) {
            case OFFER -> offers.findByOfferCodeIgnoreCase(v).map(Offer::getId).orElse(null);
            case OFFER_LETTER -> offers.findByOfferCodeIgnoreCase(v)
                    .flatMap(o -> letters.findFirstByOfferIdOrderByUploadedAtDesc(o.getId())).map(OfferLetter::getId).orElse(null);
            case CANDIDATE, RECRUITER -> users.findByEmailIgnoreCase(v).map(User::getId).orElse(null);
            case ORGANIZATION -> orgs.findByDomainIgnoreCase(AuthService.normalizeDomain(v)).map(Organization::getId).orElse(null);
        };
    }

    private Optional<Offer> offerFor(FraudReport f) {
        return switch (f.getTargetType()) {
            case OFFER -> offers.findById(f.getTargetId());
            case OFFER_LETTER -> letters.findById(f.getTargetId()).flatMap(l -> offers.findById(l.getOfferId()));
            default -> Optional.empty();
        };
    }

    private Optional<OfferLetter> letterFor(FraudReport f) {
        return switch (f.getTargetType()) {
            case OFFER -> letters.findFirstByOfferIdOrderByUploadedAtDesc(f.getTargetId());
            case OFFER_LETTER -> letters.findById(f.getTargetId());
            default -> Optional.empty();
        };
    }

    private String targetLabel(FraudTargetType type, UUID id) {
        return switch (type) {
            case OFFER -> offers.findById(id).map(o -> "Offer " + o.getOfferCode()).orElse(null);
            case OFFER_LETTER -> letters.findById(id).flatMap(l -> offers.findById(l.getOfferId()))
                    .map(o -> "Offer Letter for " + o.getOfferCode()).orElse(null);
            case CANDIDATE, RECRUITER -> users.findById(id).map(u -> u.getFullName() + " <" + u.getEmail() + ">").orElse(null);
            case ORGANIZATION -> orgs.findById(id).map(o -> o.getName() + " (" + o.getDomain() + ")").orElse(null);
        };
    }

    private String blacklistLabel(BlacklistTargetType type, UUID id) {
        return switch (type) {
            case ORGANIZATION -> targetLabel(FraudTargetType.ORGANIZATION, id);
            case CANDIDATE -> targetLabel(FraudTargetType.CANDIDATE, id);
            case RECRUITER -> targetLabel(FraudTargetType.RECRUITER, id);
        };
    }

    private FraudReportView view(FraudReport f) {
        String reporter = users.findById(f.getReporterId()).map(User::getFullName).orElse(null);
        return new FraudReportView(f.getId(), f.getReporterId(), reporter, f.getTargetType(), f.getTargetId(),
                targetLabel(f.getTargetType(), f.getTargetId()), f.getReason(), f.getEvidenceText(), f.getStatus(),
                f.getReviewedByCoordinatorId(), f.getDecisionReason(), f.getCreatedAt(), f.getReviewedAt());
    }

    private BlacklistView view(BlacklistEntry b) {
        return new BlacklistView(b.getId(), b.getTargetType(), b.getTargetId(), blacklistLabel(b.getTargetType(), b.getTargetId()),
                b.getFraudReportId(), b.getReason(), b.isActive(), b.getCreatedByCoordinatorId(), b.getCreatedAt());
    }

    private AppealView view(Appeal a) {
        BlacklistEntry b = blacklist.findById(a.getBlacklistEntryId()).orElse(null);
        String appellant = users.findById(a.getAppellantId()).map(User::getFullName).orElse(null);
        return new AppealView(a.getId(), a.getBlacklistEntryId(), b == null ? null : b.getTargetType(),
                b == null ? null : blacklistLabel(b.getTargetType(), b.getTargetId()), a.getAppellantId(), appellant,
                a.getExplanation(), a.getStatus(), a.getResolvedByCoordinatorId(), a.getDecisionReason(),
                a.getCreatedAt(), a.getResolvedAt());
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
