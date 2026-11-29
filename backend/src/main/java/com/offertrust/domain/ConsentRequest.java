package com.offertrust.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "consent_requests")
@Getter @Setter @NoArgsConstructor
public class ConsentRequest {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID recruiterId;
    @Column(nullable = false)
    private UUID candidateId;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private ConsentScope scope;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private ConsentStatus status = ConsentStatus.PENDING;
    @Column(nullable = false)
    private Instant requestedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    private Instant respondedAt;
}
