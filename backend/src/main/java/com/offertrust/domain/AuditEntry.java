package com.offertrust.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_entries")
@Getter @Setter @NoArgsConstructor
public class AuditEntry {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, unique = true)
    private long sequenceNumber;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private AuditEventType eventType;
    @Column(nullable = false)
    private String entityType;
    @Column(nullable = false)
    private UUID entityId;
    private UUID actorId;
    @Column(nullable = false, length = 64)
    private String payloadHash;
    @Column(nullable = false, length = 64)
    private String previousHash;
    @Column(nullable = false, length = 64)
    private String entryHash;
    @Column(nullable = false)
    private Instant createdAt;
}
