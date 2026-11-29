package com.offertrust.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "appeals")
@Getter @Setter @NoArgsConstructor
public class Appeal {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID blacklistEntryId;
    @Column(nullable = false)
    private UUID appellantId;
    @Column(nullable = false, length = 4000)
    private String explanation;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private AppealStatus status = AppealStatus.PENDING;
    private UUID resolvedByCoordinatorId;
    @Column(length = 2000)
    private String decisionReason;
    @Column(nullable = false)
    private Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    private Instant resolvedAt;
}
