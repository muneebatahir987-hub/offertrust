package com.offertrust.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "fraud_reports")
@Getter @Setter @NoArgsConstructor
public class FraudReport {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID reporterId;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private FraudTargetType targetType;
    @Column(nullable = false)
    private UUID targetId;
    @Column(nullable = false, length = 500)
    private String reason;
    @Column(length = 4000)
    private String evidenceText;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private FraudReportStatus status = FraudReportStatus.OPEN;
    private UUID reviewedByCoordinatorId;
    @Column(length = 2000)
    private String decisionReason;
    @Column(nullable = false)
    private Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    private Instant reviewedAt;
}
