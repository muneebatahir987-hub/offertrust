package com.offertrust.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "blacklist_entries")
@Getter @Setter @NoArgsConstructor
public class BlacklistEntry {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private BlacklistTargetType targetType;
    @Column(nullable = false)
    private UUID targetId;
    @Column(nullable = false)
    private UUID fraudReportId;
    @Column(nullable = false, length = 2000)
    private String reason;
    private boolean active = true;
    @Column(nullable = false)
    private UUID createdByCoordinatorId;
    @Column(nullable = false)
    private Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
}
