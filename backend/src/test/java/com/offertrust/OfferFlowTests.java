package com.offertrust;

import com.fasterxml.jackson.databind.JsonNode;
import com.offertrust.service.PdfService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OfferFlowTests extends TestSupport {
    @Autowired PdfService pdf;

    private String orgId(String recruiterToken) throws Exception {
        return read(mvc.perform(auth(get("/api/auth/me"), recruiterToken)).andReturn()).get("organizationId").asText();
    }

    private JsonNode upload(String candidateToken, byte[] file, String orgId, String role) throws Exception {
        var req = multipart("/api/offers/upload")
                .file(new MockMultipartFile("file", "letter.pdf", "application/pdf", file))
                .param("organizationId", orgId);
        if (role != null) req.param("roleTitle", role);
        return read(mvc.perform(auth(req, candidateToken)).andExpect(status().isCreated()).andReturn());
    }

    @Test
    void recruiterIssuedOfferIsVerifiedAndPubliclyLookupable() throws Exception {
        JsonNode offer = issue(token(ACME), BOB, "Platform Engineer", 2_000_000, 1_700_000, 300_000);
        assertThat(offer.get("offerCode").asText()).matches("OT-\\d{4}-[0-9A-F]{6}");
        assertThat(offer.at("/letter/verificationStatus").asText()).isEqualTo("VERIFIED");
        assertThat(offer.at("/letter/sha256Hash").asText()).hasSize(64);

        mvc.perform(get("/api/verify/" + offer.get("offerCode").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(true))
                .andExpect(jsonPath("$.organizationName").value("Acme Corp"))
                .andExpect(jsonPath("$.verificationStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.auditTrail[0].eventType").value("OFFER_ISSUED"))
                .andExpect(jsonPath("$.candidateEmail").doesNotExist())
                .andExpect(jsonPath("$.ctcAmount").doesNotExist());
        mvc.perform(get("/api/verify/OT-0000-NOPE00")).andExpect(jsonPath("$.found").value(false));
    }

    @Test
    void issuanceRejectsInconsistentCompensation() throws Exception {
        mvc.perform(auth(post("/api/offers/issue"), token(ACME)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("candidateEmail", BOB, "roleTitle", "X", "ctcAmount", 100,
                                "fixedAmount", 50, "variableAmount", 10))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void candidateUploadIsExtractedScoredAndPendingThenVerifiedByMatchingOrg() throws Exception {
        String cand = newCandidate(unique("up") + "@student.example");
        byte[] letter = pdf.render("Offer", List.of("Company: Acme Corp", "Role: QA Engineer",
                "CTC: 10,00,000 INR", "Fixed: 9,00,000 INR", "Variable: 1,00,000 INR"));
        JsonNode up = upload(cand, letter, orgId(token(ACME)), null);

        assertThat(up.get("roleTitle").asText()).isEqualTo("QA Engineer");
        assertThat(up.get("ctcAmount").decimalValue().intValue()).isEqualTo(1_000_000);
        assertThat(up.at("/letter/verificationStatus").asText()).isEqualTo("PENDING_VERIFICATION");
        assertThat(up.at("/letter/extracted/provider").asText()).isEqualTo("heuristic");
        assertThat(up.at("/letter/extracted/company").asText()).isEqualTo("Acme Corp");
        assertThat(up.at("/letter/fraudScore").asInt()).isZero();
        String letterId = up.at("/letter/id").asText();

        // Nimbus recruiter cannot verify Acme's letter
        mvc.perform(auth(post("/api/offers/letters/" + letterId + "/verify"), token(NIMBUS))).andExpect(status().isForbidden());
        // Acme sees it as pending and verifies it
        JsonNode pending = read(mvc.perform(auth(get("/api/offers/pending"), token(ACME))).andReturn());
        assertThat(pending.findValuesAsText("offerCode")).contains(up.get("offerCode").asText());
        mvc.perform(auth(post("/api/offers/letters/" + letterId + "/verify"), token(ACME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.letter.verificationStatus").value("VERIFIED"));
        // can't verify twice
        mvc.perform(auth(post("/api/offers/letters/" + letterId + "/verify"), token(ACME))).andExpect(status().isConflict());
    }

    @Test
    void duplicateHashIsDetectedAndScored() throws Exception {
        String cand = newCandidate(unique("dup") + "@student.example");
        byte[] letter = pdf.render("Offer", List.of("Company: Nimbus Labs", "Role: " + unique("Role "), "CTC: 500000 INR"));
        String nimbusOrg = orgId(token(NIMBUS));
        JsonNode first = upload(cand, letter, nimbusOrg, null);
        assertThat(first.at("/letter/duplicateOfOfferId").isNull()).isTrue();

        String other = newCandidate(unique("dup2") + "@student.example");
        JsonNode second = upload(other, letter, nimbusOrg, null);
        assertThat(second.at("/letter/duplicateOfOfferId").asText()).isEqualTo(first.get("id").asText());
        assertThat(second.at("/letter/duplicateOfOfferCode").asText()).isEqualTo(first.get("offerCode").asText());
        assertThat(second.at("/letter/fraudScore").asInt()).isGreaterThanOrEqualTo(60);
        assertThat(second.at("/letter/fraudSignals/0").asText()).contains("SHA-256");

        // public file-hash lookup recognises the file
        mvc.perform(multipart("/api/verify/file").file(new MockMultipartFile("file", "x.pdf", "application/pdf", letter)))
                .andExpect(jsonPath("$.found").value(true))
                .andExpect(jsonPath("$.offerCode").value(first.get("offerCode").asText()));
    }

    @Test
    void sameCandidateOrgRoleIsFlaggedAsDuplicate() throws Exception {
        String cand = newCandidate(unique("tuple") + "@student.example");
        String acmeOrg = orgId(token(ACME));
        JsonNode first = upload(cand, pdf.render("A", List.of("Company: Acme Corp", "version one")), acmeOrg, "Designer");
        JsonNode second = upload(cand, pdf.render("B", List.of("Company: Acme Corp", "version two")), acmeOrg, "designer");
        assertThat(second.at("/letter/duplicateOfOfferId").asText()).isEqualTo(first.get("id").asText());
        assertThat(second.at("/letter/fraudScore").asInt()).isGreaterThanOrEqualTo(30);
    }

    @Test
    void mismatchAndUnverifiedOrgRaiseScore() throws Exception {
        String cand = newCandidate(unique("mm") + "@student.example");
        JsonNode orgs = read(mvc.perform(get("/api/organizations")).andReturn());
        String quickhire = null;
        for (JsonNode o : orgs) if (o.get("domain").asText().equals("quickhire-jobs.biz")) quickhire = o.get("id").asText();
        byte[] letter = pdf.render("Offer", List.of("Company: QuickHire Global", "Role: Intern",
                "CTC: 6 LPA", "Fixed: 5 LPA", "Variable: 3 LPA", "Pay a registration fee of 4999 to confirm",
                "Contact: hr.quickhire@gmail.com"));
        JsonNode up = upload(cand, letter, quickhire, null);
        // 25 mismatch + 15 unverified org + 20 fee + 10 free mail
        assertThat(up.at("/letter/fraudScore").asInt()).isEqualTo(70);
        assertThat(up.get("ctcAmount").decimalValue().intValue()).isEqualTo(600_000);
    }

    @Test
    void onlyOwningCandidateCanUpdateStatusAndTransitionsAreValidated() throws Exception {
        String email = unique("st") + "@student.example";
        String cand = newCandidate(email);
        JsonNode offer = issue(token(NIMBUS), email, "SRE", 1_000_000, 1_000_000, 0);
        String id = offer.get("id").asText();

        mvc.perform(auth(patch("/api/offers/" + id + "/status"), token(ALICE)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "ACCEPTED")))).andExpect(status().isForbidden());
        mvc.perform(auth(patch("/api/offers/" + id + "/status"), cand).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "ACCEPTED")))).andExpect(status().isOk())
                .andExpect(jsonPath("$.candidateStatus").value("ACCEPTED"));
        mvc.perform(auth(patch("/api/offers/" + id + "/status"), cand).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "OFFERED")))).andExpect(status().isBadRequest());
        mvc.perform(auth(patch("/api/offers/" + id + "/status"), cand).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "JOINED")))).andExpect(status().isOk());
    }

    @Test
    void letterDownloadIsAccessControlled() throws Exception {
        JsonNode offer = issue(token(ACME), ALICE, "Backend Engineer", 1_000_000, 900_000, 100_000);
        String url = "/api/offers/letters/" + offer.at("/letter/id").asText() + "/file";
        mvc.perform(auth(get(url), token(ALICE))).andExpect(status().isOk());
        mvc.perform(auth(get(url), token(BOB))).andExpect(status().isForbidden());
        mvc.perform(auth(get(url), token(NIMBUS))).andExpect(status().isForbidden());
    }

    @Test
    void transparencyOnlyAggregatesVerifiedAndHidesIdentity() throws Exception {
        String body = mvc.perform(get("/api/transparency/stats")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode stats = mapper.readTree(body);
        assertThat(stats.get("totalVerifiedOffers").asLong()).isGreaterThan(0);
        assertThat(body).doesNotContain("@student.demo").doesNotContain("Alice").doesNotContain("Product Analyst");
        JsonNode first = stats.get("stats").get(0);
        assertThat(first.has("medianCtc")).isTrue();
        assertThat(first.has("avgFixed")).isTrue();
    }
}
