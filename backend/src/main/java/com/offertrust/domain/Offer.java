package com.offertrust.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "offers", indexes = {
        @Index(name = "idx_offer_candidate", columnList = "candidateId"),
        @Index(name = "idx_offer_org", columnList = "organizationId")})
@Getter @Setter @NoArgsConstructor
public class Offer {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, unique = true)
    private String offerCode;
    @Column(nullable = false)
    private UUID candidateId;
    @Column(nullable = false)
    private UUID organizationId;
    private UUID issuedByRecruiterId;
    @Column(nullable = false)
    private String roleTitle;
    @Column(precision = 15, scale = 2)
    private BigDecimal ctcAmount;
    @Column(precision = 15, scale = 2)
    private BigDecimal fixedAmount;
    @Column(precision = 15, scale = 2)
    private BigDecimal variableAmount;
    @Column(nullable = false, length = 3)
    private String currency = "INR";
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private CandidateStatus candidateStatus = CandidateStatus.OFFERED;
    @Column(nullable = false)
    private Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    private Instant expiresAt;
}
