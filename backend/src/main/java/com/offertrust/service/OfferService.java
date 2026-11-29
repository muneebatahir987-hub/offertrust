package com.offertrust.service;

import com.offertrust.config.ApiException;
import com.offertrust.domain.*;
import com.offertrust.repo.OfferLetterRepository;
import com.offertrust.repo.OfferRepository;
import com.offertrust.repo.OrganizationRepository;
import com.offertrust.repo.UserRepository;
import com.offertrust.service.analysis.AnalysisModels.ExtractedOffer;
import com.offertrust.service.analysis.AnalysisModels.FraudAssessment;
import com.offertrust.service.analysis.LetterDraftService;
import com.offertrust.service.analysis.OfferAnalysisService;
import com.offertrust.web.dto.Dtos.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class OfferService {
    public static final Set<String> ALLOWED_TYPES = Set.of("application/pdf", "image/png", "image/jpeg");
    public static final long MAX_BYTES = 10L * 1024 * 1024;

    private static final Map<CandidateStatus, Set<CandidateStatus>> TRANSITIONS = Map.of(
            CandidateStatus.OFFERED, EnumSet.of(CandidateStatus.ACCEPTED, CandidateStatus.DECLINED,
                    CandidateStatus.WITHDRAWN, CandidateStatus.JOINED),
            CandidateStatus.ACCEPTED, EnumSet.of(CandidateStatus.JOINED, CandidateStatus.WITHDRAWN),
            CandidateStatus.DECLINED, EnumSet.noneOf(CandidateStatus.class),
            CandidateStatus.WITHDRAWN, EnumSet.noneOf(CandidateStatus.class),
            CandidateStatus.JOINED, EnumSet.noneOf(CandidateStatus.class));

    private final OfferRepository offers;
    private final OfferLetterRepository letters;
    private final OrganizationRepository orgs;
    private final UserRepository users;
    private final LedgerService ledger;
    private final PdfService pdf;
    private final OfferAnalysisService analysis;
    private final ViewMapper views;
    private final LetterDraftService letterDrafts;
    private final SecureRandom random = new SecureRandom();

    /** A file received from a client (decoupled from MultipartFile so the seeder and tests can call it). */
    public record IncomingFile(String fileName, String contentType, byte[] data) {}

    // ------------------------------------------------------------------ issuance

    @Transactional
    public OfferView issue(User recruiter, IssueOfferRequest r, IncomingFile attached) {
        if (recruiter.getRole() != Role.RECRUITER) throw ApiException.forbidden("Only Recruiters can issue Offers");
        Organization org = recruiter.getOrganizationId() == null ? null : orgs.findById(recruiter.getOrganizationId()).orElse(null);
        assertCanActForOrganization(recruiter, org);
        User candidate = users.findByEmailIgnoreCase(r.candidateEmail().trim())
                .orElseThrow(() -> ApiException.notFound("No Candidate account exists for " + r.candidateEmail()));
        if (candidate.getRole() != Role.CANDIDATE) throw ApiException.badRequest(r.candidateEmail() + " is not a Candidate");
        if (candidate.isBlacklisted()) throw ApiException.forbidden("Candidate is blacklisted; Offers cannot be issued");
        validateCompensation(r.ctcAmount(), r.fixedAmount(), r.variableAmount(), true);

        Offer o = new Offer();
        o.setOfferCode(newOfferCode());
        o.setCandidateId(candidate.getId());
        o.setOrganizationId(org.getId());
        o.setIssuedByRecruiterId(recruiter.getId());
        o.setRoleTitle(r.roleTitle().trim());
        o.setCtcAmount(r.ctcAmount());
        o.setFixedAmount(r.fixedAmount());
        o.setVariableAmount(r.variableAmount());
        o.setCurrency(currency(r.currency(), null));
        o.setExpiresAt(expiry(r.expiresAt()));
        offers.save(o);

        IncomingFile file = attached != null ? validateFile(attached) : generatedLetter(o, org, candidate, recruiter, r.letterBody());
        OfferLetter l = new OfferLetter();
        l.setOfferId(o.getId());
        l.setFileName(file.fileName());
        l.setContentType(file.contentType());
        l.setFileSize(file.data().length);
        l.setFileData(file.data());
        l.setSha256Hash(HashUtil.sha256Hex(file.data()));
        l.setVerificationStatus(VerificationStatus.VERIFIED);
        l.setVerifiedByUserId(recruiter.getId());
        l.setVerifiedAt(now());
        l.setFraudScore(0);
        l.setFraudSignals("[]");
        l.setExtractedJson(views.toJson(extractedMap("issued", null, org.getName(), o.getRoleTitle(), o.getCurrency(),
                o.getCtcAmount(), o.getFixedAmount(), o.getVariableAmount())));
        letters.findFirstBySha256HashOrderByUploadedAtAsc(l.getSha256Hash()).ifPresent(prev -> {
            throw ApiException.conflict("This exact file is already registered as an Offer Letter");
        });
        letters.save(l);

        ledger.append(AuditEventType.OFFER_ISSUED, "Offer", o.getId(), recruiter.getId(), Map.of(
                "offerCode", o.getOfferCode(), "organizationId", org.getId().toString(),
                "candidateId", candidate.getId().toString(), "roleTitle", o.getRoleTitle(),
                "ctc", String.valueOf(o.getCtcAmount()), "letterId", l.getId().toString(),
                "sha256Hash", l.getSha256Hash(), "verificationStatus", l.getVerificationStatus().name()));
        return views.offer(o, l);
    }

    // ------------------------------------------------------------------ candidate upload

    @Transactional
    public OfferView upload(User candidate, UploadOfferRequest r, IncomingFile incoming) {
        if (candidate.getRole() != Role.CANDIDATE) throw ApiException.forbidden("Only Candidates can upload Offer Letters");
        if (candidate.isBlacklisted()) throw ApiException.forbidden("Your account is blacklisted; you may submit an Appeal");
        IncomingFile file = validateFile(incoming);
        Organization org = resolveOrganization(r);
        String hash = HashUtil.sha256Hex(file.data());

        OfferAnalysisService.Analysis a = analysis.analyze(file.data(), file.contentType(), file.fileName());
        ExtractedOffer ex = a.extracted();

        String role = firstNonBlank(r.roleTitle(), ex.role(), "Unspecified role");
        BigDecimal ctc = r.ctcAmount() != null ? r.ctcAmount() : ex.ctc();
        BigDecimal fixed = r.fixedAmount() != null ? r.fixedAmount() : ex.fixed();
        BigDecimal variable = r.variableAmount() != null ? r.variableAmount() : ex.variable();
        validateCompensation(ctc, fixed, variable, false);

        Offer hashDuplicate = letters.findFirstBySha256HashOrderByUploadedAtAsc(hash)
                .flatMap(l -> offers.findById(l.getOfferId())).orElse(null);
        Offer tupleDuplicate = hashDuplicate != null ? null : offers
                .findByCandidateIdAndOrganizationIdAndRoleTitleIgnoreCase(candidate.getId(), org.getId(), role).stream()
                .filter(o -> letters.findFirstByOfferIdOrderByUploadedAtDesc(o.getId())
                        .map(l -> l.getVerificationStatus() == VerificationStatus.VERIFIED
                                || l.getVerificationStatus() == VerificationStatus.PENDING_VERIFICATION)
                        .orElse(false))
                .findFirst().orElse(null);

        FraudAssessment fa = analysis.assess(a,
                hashDuplicate == null ? null : hashDuplicate.getOfferCode(),
                tupleDuplicate == null ? null : tupleDuplicate.getOfferCode(),
                org, ctc, fixed, variable);

        Offer o = new Offer();
        o.setOfferCode(newOfferCode());
        o.setCandidateId(candidate.getId());
        o.setOrganizationId(org.getId());
        o.setRoleTitle(role.length() > 150 ? role.substring(0, 150) : role);
        o.setCtcAmount(ctc);
        o.setFixedAmount(fixed);
        o.setVariableAmount(variable);
        o.setCurrency(currency(r.currency(), ex.currency()));
        o.setExpiresAt(expiry(r.expiresAt()));
        offers.save(o);

        OfferLetter l = new OfferLetter();
        l.setOfferId(o.getId());
        l.setFileName(file.fileName());
        l.setContentType(file.contentType());
        l.setFileSize(file.data().length);
        l.setFileData(file.data());
        l.setSha256Hash(hash);
        l.setVerificationStatus(VerificationStatus.PENDING_VERIFICATION);
        l.setExtractedJson(views.toJson(extractedMap(a.provider(), a.primary().model(), ex.company(), ex.role(),
                ex.currency(), ex.ctc(), ex.fixed(), ex.variable())));
        l.setFraudScore(fa.score());
        l.setFraudSignals(views.toJson(fa.signals()));
        Offer dup = hashDuplicate != null ? hashDuplicate : tupleDuplicate;
        l.setDuplicateOfOfferId(dup == null ? null : dup.getId());
        letters.save(l);

        Map<String, Object> payload = new HashMap<>();
        payload.put("offerCode", o.getOfferCode());
        payload.put("letterId", l.getId().toString());
        payload.put("sha256Hash", hash);
        payload.put("organizationId", org.getId().toString());
        payload.put("fraudScore", fa.score());
        payload.put("analysisProvider", a.provider());
        payload.put("duplicateOfOfferId", dup == null ? "" : dup.getId().toString());
        ledger.append(AuditEventType.LETTER_UPLOADED, "OfferLetter", l.getId(), candidate.getId(), payload);
        return views.offer(o, l);
    }

    /** Existing Organization by id, or (when not listed) find-or-create an unverified one by domain. */
    private Organization resolveOrganization(UploadOfferRequest r) {
        if (r.organizationId() != null) {
            return orgs.findById(r.organizationId()).orElseThrow(() -> ApiException.notFound("Organization not found"));
        }
        if (r.organizationName() == null || r.organizationName().isBlank()
                || r.organizationDomain() == null || r.organizationDomain().isBlank()) {
            throw ApiException.badRequest("Select the issuing Organization, or enter its name and website domain");
        }
        String domain = AuthService.normalizeDomain(r.organizationDomain());
        if (!domain.matches("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*\\.[a-z]{2,}$")) {
            throw ApiException.badRequest("'" + r.organizationDomain().trim() + "' is not a valid domain (e.g. company.com)");
        }
        return orgs.findByDomainIgnoreCase(domain).orElseGet(() -> {
            Organization o = new Organization();
            o.setName(r.organizationName().trim());
            o.setDomain(domain);
            o.setType(OrganizationType.EMPLOYER);
            o.setVerified(false);
            log.info("Candidate-submitted Organization '{}' ({}) created as unverified", o.getName(), domain);
            return orgs.save(o);
        });
    }

    // ------------------------------------------------------------------ AI letter drafting

    @Transactional(readOnly = true)
    public DraftLetterResponse draftLetter(User recruiter, DraftLetterRequest r) {
        if (recruiter.getRole() != Role.RECRUITER) throw ApiException.forbidden("Only Recruiters can draft Offer Letters");
        Organization org = recruiter.getOrganizationId() == null ? null : orgs.findById(recruiter.getOrganizationId()).orElse(null);
        if (org == null) throw ApiException.badRequest("Recruiter is not linked to an Organization");
        String candidateName = users.findByEmailIgnoreCase(r.candidateEmail().trim())
                .filter(u -> u.getRole() == Role.CANDIDATE).map(User::getFullName).orElse("Candidate");
        return letterDrafts.draft(recruiter, org, candidateName, r);
    }

    // ------------------------------------------------------------------ verification

    @Transactional
    public OfferView verify(User actor, UUID letterId) {
        OfferLetter l = pendingLetterFor(actor, letterId);
        l.setVerificationStatus(VerificationStatus.VERIFIED);
        l.setVerifiedByUserId(actor.getId());
        l.setVerifiedAt(now());
        l.setRejectionReason(null);
        letters.save(l);
        ledger.append(AuditEventType.LETTER_VERIFIED, "OfferLetter", l.getId(), actor.getId(),
                Map.of("letterId", l.getId().toString(), "offerId", l.getOfferId().toString(), "sha256Hash", l.getSha256Hash()));
        return views.offer(offers.findById(l.getOfferId()).orElseThrow(), l);
    }

    @Transactional
    public OfferView reject(User actor, UUID letterId, String reason) {
        OfferLetter l = pendingLetterFor(actor, letterId);
        l.setVerificationStatus(VerificationStatus.REJECTED);
        l.setVerifiedByUserId(actor.getId());
        l.setVerifiedAt(now());
        l.setRejectionReason(reason.trim());
        letters.save(l);
        ledger.append(AuditEventType.LETTER_REJECTED, "OfferLetter", l.getId(), actor.getId(),
                Map.of("letterId", l.getId().toString(), "offerId", l.getOfferId().toString(),
                        "sha256Hash", l.getSha256Hash(), "reason", reason.trim()));
        return views.offer(offers.findById(l.getOfferId()).orElseThrow(), l);
    }

    private OfferLetter pendingLetterFor(User actor, UUID letterId) {
        OfferLetter l = letters.findById(letterId).orElseThrow(() -> ApiException.notFound("Offer Letter not found"));
        Offer o = offers.findById(l.getOfferId()).orElseThrow();
        if (actor.getRole() == Role.RECRUITER) {
            if (!o.getOrganizationId().equals(actor.getOrganizationId())) {
                throw ApiException.forbidden("Only Recruiters of the issuing Organization can verify this Offer Letter");
            }
            assertCanActForOrganization(actor, orgs.findById(o.getOrganizationId()).orElse(null));
        } else if (actor.getRole() != Role.COORDINATOR) {
            throw ApiException.forbidden("Only Recruiters or Coordinators can verify Offer Letters");
        }
        if (l.getVerificationStatus() != VerificationStatus.PENDING_VERIFICATION) {
            throw ApiException.conflict("Offer Letter is already " + l.getVerificationStatus());
        }
        return l;
    }

    private void assertCanActForOrganization(User recruiter, Organization org) {
        if (recruiter.isBlacklisted()) throw ApiException.forbidden("Recruiter is blacklisted");
        if (org == null) throw ApiException.badRequest("Recruiter is not linked to an Organization");
        if (org.isBlacklisted()) throw ApiException.forbidden("Organization is blacklisted");
        if (!org.isVerified()) throw ApiException.forbidden("Organization is not yet verified by a Coordinator");
    }

    // ------------------------------------------------------------------ lifecycle

    @Transactional
    public OfferView updateStatus(User candidate, UUID offerId, CandidateStatus next) {
        Offer o = offers.findById(offerId).orElseThrow(() -> ApiException.notFound("Offer not found"));
        if (!o.getCandidateId().equals(candidate.getId())) {
            throw ApiException.forbidden("Only the owning Candidate can update this Offer's status");
        }
        CandidateStatus prev = o.getCandidateStatus();
        if (!TRANSITIONS.get(prev).contains(next)) {
            throw ApiException.badRequest("Cannot change status from " + prev + " to " + next);
        }
        o.setCandidateStatus(next);
        offers.save(o);
        ledger.append(AuditEventType.STATUS_UPDATED, "Offer", o.getId(), candidate.getId(),
                Map.of("offerCode", o.getOfferCode(), "from", prev.name(), "to", next.name()));
        return views.offer(o, letters.findFirstByOfferIdOrderByUploadedAtDesc(o.getId()).orElse(null));
    }

    // ------------------------------------------------------------------ queries

    @Transactional(readOnly = true)
    public List<OfferView> forCandidate(User candidate) {
        return views.offers(offers.findByCandidateIdOrderByIssuedAtDesc(candidate.getId()));
    }

    @Transactional(readOnly = true)
    public List<OfferView> forOrganization(User recruiter) {
        if (recruiter.getOrganizationId() == null) return List.of();
        return views.offers(offers.findByOrganizationIdOrderByIssuedAtDesc(recruiter.getOrganizationId()));
    }

    @Transactional(readOnly = true)
    public List<OfferView> pending(User actor) {
        List<OfferLetter> pending = actor.getRole() == Role.COORDINATOR
                ? letters.findByVerificationStatus(VerificationStatus.PENDING_VERIFICATION)
                : actor.getOrganizationId() == null ? List.of()
                : letters.findByOrganizationAndStatus(actor.getOrganizationId(), VerificationStatus.PENDING_VERIFICATION);
        return views.offers(offers.findAllById(pending.stream().map(OfferLetter::getOfferId).toList()));
    }

    @Transactional(readOnly = true)
    public OfferLetter letterForDownload(User actor, UUID letterId) {
        OfferLetter l = letters.findById(letterId).orElseThrow(() -> ApiException.notFound("Offer Letter not found"));
        Offer o = offers.findById(l.getOfferId()).orElseThrow();
        boolean allowed = actor.getRole() == Role.COORDINATOR
                || o.getCandidateId().equals(actor.getId())
                || (actor.getRole() == Role.RECRUITER && o.getOrganizationId().equals(actor.getOrganizationId()));
        if (!allowed) throw ApiException.forbidden("You cannot access this Offer Letter");
        return l;
    }

    @Transactional(readOnly = true)
    public PublicVerification publicLookup(String offerCode) {
        return offers.findByOfferCodeIgnoreCase(offerCode.trim())
                .map(o -> publicView(o, letters.findFirstByOfferIdOrderByUploadedAtDesc(o.getId()).orElse(null)))
                .orElseGet(() -> notFound("No Offer found with ID " + offerCode.trim()));
    }

    @Transactional(readOnly = true)
    public PublicVerification publicLookupByFile(byte[] data) {
        String hash = HashUtil.sha256Hex(data);
        return letters.findFirstBySha256HashOrderByUploadedAtAsc(hash)
                .map(l -> publicView(offers.findById(l.getOfferId()).orElseThrow(), l))
                .orElseGet(() -> new PublicVerification(false, "This file does not match any registered Offer Letter",
                        null, null, null, null, null, null, hash, null, null, null, null, null));
    }

    private PublicVerification publicView(Offer o, OfferLetter l) {
        Organization org = orgs.findById(o.getOrganizationId()).orElse(null);
        List<UUID> ids = new ArrayList<>(List.of(o.getId()));
        if (l != null) ids.add(l.getId());
        return new PublicVerification(true, null, o.getOfferCode(), org == null ? null : org.getName(),
                org != null && org.isVerified(), o.getRoleTitle(),
                l == null ? null : l.getVerificationStatus(), o.getCandidateStatus(),
                l == null ? null : l.getSha256Hash(), o.getIssuedAt(), l == null ? null : l.getVerifiedAt(),
                o.getExpiresAt(), o.getIssuedByRecruiterId() != null, ledger.forEntities(ids));
    }

    private static PublicVerification notFound(String msg) {
        return new PublicVerification(false, msg, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /** Marks PENDING_VERIFICATION letters whose Offer has passed its expiry date as EXPIRED. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    @Transactional
    public int expireOverdue() {
        List<OfferLetter> overdue = letters.findPendingExpired(Instant.now());
        overdue.forEach(l -> l.setVerificationStatus(VerificationStatus.EXPIRED));
        letters.saveAll(overdue);
        if (!overdue.isEmpty()) log.info("Expired {} pending Offer Letters", overdue.size());
        return overdue.size();
    }

    // ------------------------------------------------------------------ helpers

    public static IncomingFile validateFile(IncomingFile f) {
        if (f == null || f.data() == null || f.data().length == 0) throw ApiException.badRequest("A non-empty file is required");
        if (f.data().length > MAX_BYTES) throw ApiException.badRequest("File exceeds the 10 MB limit");
        String ct = f.contentType() == null ? "" : f.contentType().toLowerCase().split(";")[0].trim();
        if (ct.equals("image/jpg")) ct = "image/jpeg";
        String name = f.fileName() == null || f.fileName().isBlank() ? "offer-letter" : f.fileName().trim();
        if (!ALLOWED_TYPES.contains(ct)) {
            String lower = name.toLowerCase();
            if (lower.endsWith(".pdf")) ct = "application/pdf";
            else if (lower.endsWith(".png")) ct = "image/png";
            else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) ct = "image/jpeg";
            else throw ApiException.badRequest("Only PDF, PNG or JPEG Offer Letters are accepted");
        }
        return new IncomingFile(name.length() > 200 ? name.substring(0, 200) : name, ct, f.data());
    }

    private IncomingFile generatedLetter(Offer o, Organization org, User candidate, User recruiter, String body) {
        List<String> lines = new ArrayList<>(List.of(
                "Offer ID: " + o.getOfferCode(),
                "Company: " + org.getName(),
                "Organization Domain: " + org.getDomain(),
                "Candidate: " + candidate.getFullName(),
                "Role: " + o.getRoleTitle(),
                "CTC: " + o.getCtcAmount().toPlainString() + " " + o.getCurrency(),
                "Fixed: " + o.getFixedAmount().toPlainString() + " " + o.getCurrency(),
                "Variable: " + o.getVariableAmount().toPlainString() + " " + o.getCurrency(),
                "Issued: " + o.getIssuedAt().toString()));
        if (o.getExpiresAt() != null) lines.add("Valid until: " + o.getExpiresAt());
        lines.add("Issued by: " + recruiter.getFullName() + " <" + recruiter.getEmail() + ">");
        lines.add("Verify this Offer Letter on OfferTrust using the Offer ID above.");
        boolean hasBody = body != null && !body.isBlank();
        String title = hasBody ? "Offer of Employment - " + org.getName() : "OfferTrust Verified Offer Letter";
        byte[] data = pdf.render(title, lines, hasBody ? body.trim() : null);
        return new IncomingFile(o.getOfferCode() + ".pdf", "application/pdf", data);
    }

    private String newOfferCode() {
        String code;
        do {
            code = "OT-" + Year.now(ZoneOffset.UTC).getValue() + "-" + String.format("%06X", random.nextInt(0x1000000));
        } while (offers.existsByOfferCode(code));
        return code;
    }

    private static void validateCompensation(BigDecimal ctc, BigDecimal fixed, BigDecimal variable, boolean strict) {
        for (BigDecimal v : new BigDecimal[]{ctc, fixed, variable}) {
            if (v != null && v.signum() < 0) throw ApiException.badRequest("Compensation amounts cannot be negative");
        }
        if (strict && fixed.add(variable).subtract(ctc).abs().compareTo(ctc.multiply(BigDecimal.valueOf(0.01))) > 0) {
            throw ApiException.badRequest("Fixed + variable must equal CTC (within 1%)");
        }
    }

    private static Instant expiry(LocalDate d) {
        if (d == null) return null;
        Instant i = d.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1);
        if (i.isBefore(Instant.now())) throw ApiException.badRequest("Expiry date must be in the future");
        return i;
    }

    private static String currency(String requested, String extracted) {
        String c = firstNonBlank(requested, extracted, "INR");
        return c.trim().toUpperCase().substring(0, Math.min(3, c.trim().length()));
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v.trim();
        return null;
    }

    private static Map<String, Object> extractedMap(String provider, String model, String company, String role,
                                                    String currency, BigDecimal ctc, BigDecimal fixed, BigDecimal variable) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("provider", provider);
        m.put("model", model);
        m.put("company", company);
        m.put("role", role);
        m.put("currency", currency);
        m.put("ctc", ctc);
        m.put("fixed", fixed);
        m.put("variable", variable);
        return m;
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
