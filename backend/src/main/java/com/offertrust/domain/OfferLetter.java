package com.offertrust.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "offer_letters", indexes = {
        @Index(name = "idx_letter_hash", columnList = "sha256Hash"),
        @Index(name = "idx_letter_offer", columnList = "offerId")})
@Getter @Setter @NoArgsConstructor
public class OfferLetter {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID offerId;
    @Column(nullable = false)
    private String fileName;
    @Column(nullable = false)
    private String contentType;
    private long fileSize;
    /** Stored in PostgreSQL as bytea, never on local disk. */
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(nullable = false, length = 20_000_000)
    private byte[] fileData;
    @Column(nullable = false, length = 64)
    private String sha256Hash;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private VerificationStatus verificationStatus = VerificationStatus.PENDING_VERIFICATION;
    @Column(length = 8000)
    private String extractedJson;
    private int fraudScore;
    @Column(length = 8000)
    private String fraudSignals;
    private UUID duplicateOfOfferId;
    private UUID verifiedByUserId;
    private Instant verifiedAt;
    @Column(length = 1000)
    private String rejectionReason;
    @Column(nullable = false)
    private Instant uploadedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
}
