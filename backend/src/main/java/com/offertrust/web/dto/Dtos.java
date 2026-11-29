package com.offertrust.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.offertrust.domain.*;
import jakarta.validation.constraints.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request / response contracts for the REST API (see docs/api/rest-api.md). */
public final class Dtos {
    private Dtos() {}

    // ---------- Auth ----------
    public record RegisterRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotBlank @Size(max = 120) String fullName,
            @NotNull Role role,
            UUID organizationId,
            String organizationName,
            String organizationDomain,
            OrganizationType organizationType) {}

    /** {@code role} is optional; when given, login fails if the account has a different role. */
    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password, Role role) {}

    public record AuthResponse(String token, UserView user) {}

    public record UserView(UUID id, String email, String fullName, Role role, UUID organizationId,
                           String organizationName, boolean organizationVerified, boolean blacklisted) {}

    // ---------- Organizations ----------
    public record OrganizationView(UUID id, String name, String domain, OrganizationType type,
                                   boolean verified, boolean blacklisted, Instant createdAt) {}

    public record CreateOrganizationRequest(@NotBlank String name, @NotBlank String domain, OrganizationType type) {}

    // ---------- Offers ----------
    public record IssueOfferRequest(
            @NotBlank @Email String candidateEmail,
            @NotBlank @Size(max = 150) String roleTitle,
            @NotNull @PositiveOrZero BigDecimal ctcAmount,
            @NotNull @PositiveOrZero BigDecimal fixedAmount,
            @NotNull @PositiveOrZero BigDecimal variableAmount,
            @Size(min = 3, max = 3) String currency,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresAt,
            /** Optional letter body (e.g. an AI draft the Recruiter edited); printed below the offer summary. */
            @Size(max = 8000) String letterBody) {}

    /** Request for an AI-drafted letter body (nothing is saved). */
    public record DraftLetterRequest(
            @NotBlank @Email String candidateEmail,
            @NotBlank @Size(max = 150) String roleTitle,
            @NotNull @PositiveOrZero BigDecimal ctcAmount,
            @NotNull @PositiveOrZero BigDecimal fixedAmount,
            @NotNull @PositiveOrZero BigDecimal variableAmount,
            @Size(min = 3, max = 3) String currency,
            LocalDate joiningDate,
            LocalDate expiresAt,
            @Size(max = 150) String location,
            @Size(max = 1000) String notes) {}

    /** @param provider "adaption-ai" | "gemini" | "template" */
    public record DraftLetterResponse(String provider, String model, String text) {}

    /**
     * Identify the issuing Organization by {@code organizationId}, or (if it is not listed) by
     * {@code organizationName} + {@code organizationDomain}; a new Organization is created unverified.
     */
    public record UploadOfferRequest(
            UUID organizationId,
            @Size(max = 150) String organizationName,
            @Size(max = 120) String organizationDomain,
            @Size(max = 150) String roleTitle,
            @PositiveOrZero BigDecimal ctcAmount,
            @PositiveOrZero BigDecimal fixedAmount,
            @PositiveOrZero BigDecimal variableAmount,
            @Size(min = 3, max = 3) String currency,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresAt) {}

    public record UpdateStatusRequest(@NotNull CandidateStatus status) {}

    public record RejectRequest(@NotBlank @Size(max = 1000) String reason) {}

    public record LetterView(UUID id, String fileName, String contentType, long fileSize, String sha256Hash,
                             VerificationStatus verificationStatus, JsonNode extracted, int fraudScore,
                             List<String> fraudSignals, UUID duplicateOfOfferId, String duplicateOfOfferCode,
                             UUID verifiedByUserId, Instant verifiedAt, String rejectionReason, Instant uploadedAt) {}

    public record OfferView(UUID id, String offerCode, UUID candidateId, String candidateName, String candidateEmail,
                            UUID organizationId, String organizationName, boolean organizationVerified,
                            UUID issuedByRecruiterId, boolean issuedDirectly, String roleTitle,
                            BigDecimal ctcAmount, BigDecimal fixedAmount, BigDecimal variableAmount, String currency,
                            CandidateStatus candidateStatus, Instant issuedAt, Instant expiresAt, LetterView letter) {}

    // ---------- Public verification & ledger ----------
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PublicVerification(boolean found, String message, String offerCode, String organizationName,
                                     Boolean organizationVerified, String roleTitle,
                                     VerificationStatus verificationStatus, CandidateStatus candidateStatus,
                                     String sha256Hash, Instant issuedAt, Instant verifiedAt, Instant expiresAt,
                                     Boolean issuedDirectly, List<AuditEntryView> auditTrail) {}

    public record AuditEntryView(long sequenceNumber, AuditEventType eventType, String entityType, UUID entityId,
                                 UUID actorId, String payloadHash, String previousHash, String entryHash,
                                 Instant createdAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LedgerVerification(boolean valid, long totalEntries, String latestHash,
                                     Long firstInvalidSequence, String message) {}

    // ---------- Consent ----------
    public record CreateConsentRequest(@NotBlank @Email String candidateEmail, @NotNull ConsentScope scope) {}

    public record ConsentView(UUID id, UUID recruiterId, String recruiterName, String recruiterEmail,
                              String organizationName, UUID candidateId, String candidateName, String candidateEmail,
                              ConsentScope scope, ConsentStatus status, Instant requestedAt, Instant respondedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CandidateCheck(boolean hasConsent, ConsentScope scope, Boolean holdsVerifiedOffer,
                                 Integer verifiedOfferCount, List<VerifiedOfferView> offers) {}

    public record VerifiedOfferView(String offerCode, String organizationName, String roleTitle,
                                    BigDecimal ctcAmount, BigDecimal fixedAmount, BigDecimal variableAmount,
                                    String currency, CandidateStatus candidateStatus, Instant verifiedAt) {}

    // ---------- Transparency ----------
    public record TransparencyStat(UUID organizationId, String organizationName, String roleTitle, String currency,
                                   long verifiedCount, BigDecimal minCtc, BigDecimal medianCtc, BigDecimal maxCtc,
                                   BigDecimal avgFixed, BigDecimal avgVariable) {}

    public record TransparencyResponse(long totalVerifiedOffers, long organizationCount, List<TransparencyStat> stats) {}

    // ---------- Fraud, Blacklist, Appeals ----------
    /** Identify the target by {@code targetId} (UUID) or {@code targetReference} (offer code / email / org domain). */
    public record CreateFraudReportRequest(@NotNull FraudTargetType targetType, UUID targetId, String targetReference,
                                           @NotBlank @Size(max = 500) String reason,
                                           @Size(max = 4000) String evidenceText) {}

    public record FraudReportView(UUID id, UUID reporterId, String reporterName, FraudTargetType targetType,
                                  UUID targetId, String targetLabel, String reason, String evidenceText,
                                  FraudReportStatus status, UUID reviewedByCoordinatorId, String decisionReason,
                                  Instant createdAt, Instant reviewedAt) {}

    public record ReviewFraudReportRequest(@NotNull FraudReportStatus status,
                                           @NotBlank @Size(max = 2000) String decisionReason) {}

    /** {@code targetType} is required only when the Fraud Report targets an Offer / Offer Letter. */
    public record CreateBlacklistRequest(@NotNull UUID fraudReportId, BlacklistTargetType targetType,
                                         @NotBlank @Size(max = 2000) String reason) {}

    public record BlacklistView(UUID id, BlacklistTargetType targetType, UUID targetId, String targetLabel,
                                UUID fraudReportId, String reason, boolean active, UUID createdByCoordinatorId,
                                Instant createdAt) {}

    public record CreateAppealRequest(@NotNull UUID blacklistEntryId, @NotBlank @Size(max = 4000) String explanation) {}

    public record ResolveAppealRequest(@NotNull AppealStatus status, @NotBlank @Size(max = 2000) String decisionReason) {}

    public record AppealView(UUID id, UUID blacklistEntryId, BlacklistTargetType targetType, String targetLabel,
                             UUID appellantId, String appellantName, String explanation, AppealStatus status,
                             UUID resolvedByCoordinatorId, String decisionReason, Instant createdAt, Instant resolvedAt) {}
}
