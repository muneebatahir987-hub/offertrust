package com.offertrust.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.offertrust.domain.AuditEntry;
import com.offertrust.domain.AuditEventType;
import com.offertrust.repo.AuditEntryRepository;
import com.offertrust.web.dto.Dtos.AuditEntryView;
import com.offertrust.web.dto.Dtos.LedgerVerification;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Tamper-evident SHA-256 hash-chain ledger (ADR-0002).
 *
 * <pre>
 * entryHash = SHA-256( sequenceNumber | eventType | entityId | actorId | payloadHash | createdAtEpochMillis | previousHash )
 * </pre>
 * Fields are joined with {@code "|"}; a null actor is written as {@code "SYSTEM"}; entry #1 uses {@code previousHash = "GENESIS"}.
 */
@Service
@RequiredArgsConstructor
public class LedgerService {
    public static final String GENESIS = "GENESIS";

    private final AuditEntryRepository repo;
    private final ObjectMapper canonicalMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);

    @Transactional
    public synchronized AuditEntry append(AuditEventType type, String entityType, UUID entityId, UUID actorId,
                                          Map<String, ?> payload) {
        Optional<AuditEntry> last = repo.findTopByOrderBySequenceNumberDesc();
        AuditEntry e = new AuditEntry();
        e.setSequenceNumber(last.map(a -> a.getSequenceNumber() + 1).orElse(1L));
        e.setPreviousHash(last.map(AuditEntry::getEntryHash).orElse(GENESIS));
        e.setEventType(type);
        e.setEntityType(entityType);
        e.setEntityId(entityId);
        e.setActorId(actorId);
        e.setPayloadHash(HashUtil.sha256Hex(canonicalJson(payload)));
        e.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        e.setEntryHash(computeHash(e));
        return repo.saveAndFlush(e);
    }

    public static String computeHash(AuditEntry e) {
        String material = e.getSequenceNumber() + "|" + e.getEventType().name() + "|" + e.getEntityId() + "|"
                + (e.getActorId() == null ? "SYSTEM" : e.getActorId().toString()) + "|" + e.getPayloadHash() + "|"
                + e.getCreatedAt().toEpochMilli() + "|" + e.getPreviousHash();
        return HashUtil.sha256Hex(material);
    }

    private String canonicalJson(Map<String, ?> payload) {
        try {
            return canonicalMapper.writeValueAsString(new TreeMap<>(payload == null ? Map.of() : payload));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Transactional(readOnly = true)
    public LedgerVerification verify() {
        List<AuditEntry> all = repo.findAllByOrderBySequenceNumberAsc();
        String expectedPrev = GENESIS;
        long expectedSeq = 1;
        for (AuditEntry e : all) {
            if (e.getSequenceNumber() != expectedSeq) {
                return new LedgerVerification(false, all.size(), null, e.getSequenceNumber(),
                        "Sequence gap: expected #" + expectedSeq + " but found #" + e.getSequenceNumber());
            }
            if (!e.getPreviousHash().equals(expectedPrev)) {
                return new LedgerVerification(false, all.size(), null, e.getSequenceNumber(),
                        "Broken link at #" + e.getSequenceNumber() + ": previousHash does not match prior entryHash");
            }
            if (!computeHash(e).equals(e.getEntryHash())) {
                return new LedgerVerification(false, all.size(), null, e.getSequenceNumber(),
                        "Entry #" + e.getSequenceNumber() + " was modified: recomputed hash does not match");
            }
            expectedPrev = e.getEntryHash();
            expectedSeq++;
        }
        return new LedgerVerification(true, all.size(), all.isEmpty() ? GENESIS : expectedPrev, null,
                all.isEmpty() ? "Ledger is empty" : "All " + all.size() + " entries verified");
    }

    @Transactional(readOnly = true)
    public List<AuditEntryView> recent(int limit) {
        return repo.findAllByOrderBySequenceNumberDesc(PageRequest.of(0, Math.max(1, Math.min(limit, 1000))))
                .stream().map(LedgerService::view).toList();
    }

    @Transactional(readOnly = true)
    public List<AuditEntryView> forEntities(Collection<UUID> ids) {
        return repo.findByEntityIdInOrderBySequenceNumberAsc(ids).stream().map(LedgerService::view).toList();
    }

    public static AuditEntryView view(AuditEntry e) {
        return new AuditEntryView(e.getSequenceNumber(), e.getEventType(), e.getEntityType(), e.getEntityId(),
                e.getActorId(), e.getPayloadHash(), e.getPreviousHash(), e.getEntryHash(), e.getCreatedAt());
    }
}
