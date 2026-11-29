package com.offertrust;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ConsentTests extends TestSupport {

    private JsonNode check(String recruiter, String email) throws Exception {
        return read(mvc.perform(auth(get("/api/consent/candidate-check").param("candidateEmail", email), recruiter))
                .andExpect(status().isOk()).andReturn());
    }

    private String request(String recruiter, String email, String scope) throws Exception {
        return read(mvc.perform(auth(post("/api/consent/requests"), recruiter).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("candidateEmail", email, "scope", scope))))
                .andExpect(status().isCreated()).andReturn()).get("id").asText();
    }

    @Test
    void consentIsEnforcedPerScopeAndRevocable() throws Exception {
        String email = unique("consent") + "@student.example";
        String cand = newCandidate(email);
        issue(token(NIMBUS), email, "ML Engineer", 2_400_000, 2_000_000, 400_000);
        String acme = token(ACME);

        // No consent -> nothing
        JsonNode none = check(acme, email);
        assertThat(none.get("hasConsent").asBoolean()).isFalse();
        assertThat(none.has("verifiedOfferCount")).isFalse();
        assertThat(none.has("offers")).isFalse();

        // Pending is not consent
        String existence = request(acme, email, "EXISTENCE_ONLY");
        assertThat(check(acme, email).get("hasConsent").asBoolean()).isFalse();

        // Another recruiter cannot approve, only the candidate
        mvc.perform(auth(post("/api/consent/requests/" + existence + "/approve"), token(ALICE))).andExpect(status().isForbidden());
        mvc.perform(auth(post("/api/consent/requests/" + existence + "/approve"), cand)).andExpect(status().isOk());

        JsonNode ex = check(acme, email);
        assertThat(ex.get("hasConsent").asBoolean()).isTrue();
        assertThat(ex.get("scope").asText()).isEqualTo("EXISTENCE_ONLY");
        assertThat(ex.get("holdsVerifiedOffer").asBoolean()).isTrue();
        assertThat(ex.get("verifiedOfferCount").asInt()).isEqualTo(1);
        assertThat(ex.has("offers")).isFalse();
        assertThat(ex.toString()).doesNotContain("2400000").doesNotContain("Nimbus");

        // Consent is per recruiter
        assertThat(check(token(NIMBUS), email).get("hasConsent").asBoolean()).isFalse();

        // Full compensation
        String full = request(acme, email, "FULL_COMPENSATION");
        mvc.perform(auth(post("/api/consent/requests/" + full + "/approve"), cand)).andExpect(status().isOk());
        JsonNode fc = check(acme, email);
        assertThat(fc.get("scope").asText()).isEqualTo("FULL_COMPENSATION");
        assertThat(fc.at("/offers/0/organizationName").asText()).isEqualTo("Nimbus Labs");
        assertThat(fc.at("/offers/0/ctcAmount").decimalValue().intValue()).isEqualTo(2_400_000);
        assertThat(fc.at("/offers/0/fixedAmount").decimalValue().intValue()).isEqualTo(2_000_000);

        // Revoke both -> back to nothing
        mvc.perform(auth(post("/api/consent/requests/" + full + "/revoke"), cand)).andExpect(status().isOk());
        assertThat(check(acme, email).get("scope").asText()).isEqualTo("EXISTENCE_ONLY");
        mvc.perform(auth(post("/api/consent/requests/" + existence + "/revoke"), cand)).andExpect(status().isOk());
        assertThat(check(acme, email).get("hasConsent").asBoolean()).isFalse();

        // Revoked cannot be re-approved
        mvc.perform(auth(post("/api/consent/requests/" + existence + "/approve"), cand)).andExpect(status().isConflict());
    }

    @Test
    void deniedRequestGrantsNothingAndUnknownEmailLeaksNothing() throws Exception {
        String email = unique("deny") + "@student.example";
        String cand = newCandidate(email);
        String acme = token(ACME);
        String id = request(acme, email, "FULL_COMPENSATION");
        mvc.perform(auth(post("/api/consent/requests/" + id + "/deny"), cand))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DENIED"));
        assertThat(check(acme, email).get("hasConsent").asBoolean()).isFalse();
        assertThat(check(acme, "nobody-" + email).get("hasConsent").asBoolean()).isFalse();

        mvc.perform(auth(get("/api/consent/requests"), cand)).andExpect(jsonPath("$[0].recruiterEmail").value(ACME));
    }
}
