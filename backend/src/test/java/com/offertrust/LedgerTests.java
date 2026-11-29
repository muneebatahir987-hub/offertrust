package com.offertrust;

import com.fasterxml.jackson.databind.JsonNode;
import com.offertrust.domain.AuditEntry;
import com.offertrust.repo.AuditEntryRepository;
import com.offertrust.service.LedgerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LedgerTests extends TestSupport {
    @Autowired AuditEntryRepository repo;

    @Test
    void ledgerIsChainedAndVerifiable() throws Exception {
        issue(token(ACME), ALICE, "Ledger Tester", 1000, 1000, 0);
        JsonNode v = read(mvc.perform(get("/api/ledger/verify")).andExpect(status().isOk()).andReturn());
        assertThat(v.get("valid").asBoolean()).isTrue();
        assertThat(v.get("totalEntries").asLong()).isGreaterThan(1);

        List<AuditEntry> all = repo.findAllByOrderBySequenceNumberAsc();
        assertThat(all.get(0).getPreviousHash()).isEqualTo(LedgerService.GENESIS);
        for (int i = 1; i < all.size(); i++) {
            assertThat(all.get(i).getPreviousHash()).isEqualTo(all.get(i - 1).getEntryHash());
            assertThat(all.get(i).getSequenceNumber()).isEqualTo(i + 1L);
        }
        assertThat(v.get("latestHash").asText()).isEqualTo(all.get(all.size() - 1).getEntryHash());

        JsonNode entries = read(mvc.perform(auth(get("/api/ledger/entries"), token(COORDINATOR))).andReturn());
        assertThat(entries.get(0).get("sequenceNumber").asLong()).isEqualTo(all.size());
    }

    @Test
    void tamperingIsDetected() throws Exception {
        AuditEntry victim = repo.findAllByOrderBySequenceNumberAsc().get(0);
        String original = victim.getPayloadHash();
        try {
            victim.setPayloadHash("0".repeat(64));
            repo.saveAndFlush(victim);
            JsonNode v = read(mvc.perform(get("/api/ledger/verify")).andReturn());
            assertThat(v.get("valid").asBoolean()).isFalse();
            assertThat(v.get("firstInvalidSequence").asLong()).isEqualTo(victim.getSequenceNumber());
        } finally {
            victim.setPayloadHash(original);
            repo.saveAndFlush(victim);
        }
        assertThat(read(mvc.perform(get("/api/ledger/verify")).andReturn()).get("valid").asBoolean()).isTrue();
    }
}
