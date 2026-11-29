package com.offertrust;

import com.fasterxml.jackson.databind.JsonNode;
import com.offertrust.service.PdfService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FraudBlacklistAppealTests extends TestSupport {
    @Autowired PdfService pdf;

    private String report(String token, String type, String ref) throws Exception {
        return read(mvc.perform(auth(post("/api/fraud-reports"), token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("targetType", type, "targetReference", ref, "reason", "Suspicious",
                                "evidenceText", "evidence"))))
                .andExpect(status().isCreated()).andReturn()).get("id").asText();
    }

    private void review(String id, String status, int expected) throws Exception {
        mvc.perform(auth(patch("/api/fraud-reports/" + id), token(COORDINATOR)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", status, "decisionReason", "Reviewed evidence")))).andExpect(status().is(expected));
    }

    private String blacklist(String reportId, String targetType, int expected) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("fraudReportId", reportId, "reason", "Confirmed fraud"));
        if (targetType != null) body.put("targetType", targetType);
        var res = mvc.perform(auth(post("/api/blacklist"), token(COORDINATOR)).contentType(MediaType.APPLICATION_JSON)
                .content(json(body))).andExpect(status().is(expected)).andReturn();
        return expected == 201 ? read(res).get("id").asText() : null;
    }

    @Test
    void recruiterBlacklistBlocksIssuanceUntilAppealOverturned() throws Exception {
        String domain = unique("fraud") + ".example";
        String recruiter = newRecruiterInVerifiedOrg(domain);
        issue(recruiter, BOB, "Analyst", 100_000, 100_000, 0);

        String reportId = report(token(ALICE), "RECRUITER", "hr@" + domain);
        // Only coordinators review; can't blacklist before confirmation
        mvc.perform(auth(patch("/api/fraud-reports/" + reportId), token(ALICE)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "CONFIRMED_FRAUD", "decisionReason", "x")))).andExpect(status().isForbidden());
        review(reportId, "UNDER_REVIEW", 200);
        blacklist(reportId, null, 409);
        review(reportId, "CONFIRMED_FRAUD", 200);
        String entryId = blacklist(reportId, null, 201);
        blacklist(reportId, null, 409); // already active

        mvc.perform(auth(post("/api/offers/issue"), recruiter).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("candidateEmail", BOB, "roleTitle", "Analyst 2", "ctcAmount", 100,
                                "fixedAmount", 100, "variableAmount", 0))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Recruiter is blacklisted"));

        // Third parties cannot appeal; decision reason is mandatory
        mvc.perform(auth(post("/api/appeals"), token(BOB)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("blacklistEntryId", entryId, "explanation", "not me")))).andExpect(status().isForbidden());
        String appealId = read(mvc.perform(auth(post("/api/appeals"), recruiter).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("blacklistEntryId", entryId, "explanation", "My account was compromised"))))
                .andExpect(status().isCreated()).andReturn()).get("id").asText();
        mvc.perform(auth(post("/api/appeals/" + appealId + "/resolve"), token(COORDINATOR)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "OVERTURNED", "decisionReason", "")))).andExpect(status().isBadRequest());
        mvc.perform(auth(post("/api/appeals/" + appealId + "/resolve"), token(COORDINATOR)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "OVERTURNED", "decisionReason", "Compromise verified"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OVERTURNED"));

        mvc.perform(auth(get("/api/auth/me"), recruiter)).andExpect(jsonPath("$.blacklisted").value(false));
        issue(recruiter, BOB, "Analyst 3", 100_000, 100_000, 0);
    }

    @Test
    void upheldAppealKeepsCandidateBlacklistedAndBlocksUpload() throws Exception {
        String email = unique("bad") + "@student.example";
        String cand = newCandidate(email);
        String reportId = report(token(ACME), "CANDIDATE", email);
        review(reportId, "CONFIRMED_FRAUD", 200);
        String entryId = blacklist(reportId, null, 201);

        JsonNode orgs = read(mvc.perform(get("/api/organizations")).andReturn());
        mvc.perform(auth(multipart("/api/offers/upload")
                        .file(new MockMultipartFile("file", "a.pdf", "application/pdf", pdf.render("x", List.of("y"))))
                        .param("organizationId", orgs.get(0).get("id").asText()), cand))
                .andExpect(status().isForbidden());

        mvc.perform(auth(get("/api/blacklist"), cand)).andExpect(jsonPath("$[0].id").value(entryId));
        String appealId = read(mvc.perform(auth(post("/api/appeals"), cand).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("blacklistEntryId", entryId, "explanation", "Please reconsider"))))
                .andExpect(status().isCreated()).andReturn()).get("id").asText();
        mvc.perform(auth(post("/api/appeals/" + appealId + "/resolve"), token(COORDINATOR)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "UPHELD", "decisionReason", "Evidence stands")))).andExpect(status().isOk());
        mvc.perform(auth(get("/api/auth/me"), cand)).andExpect(jsonPath("$.blacklisted").value(true));
    }

    @Test
    void confirmedFraudOnOfferRejectsLetterAndCanBlacklistOrganization() throws Exception {
        String domain = unique("org") + ".example";
        String recruiter = newRecruiterInVerifiedOrg(domain);
        JsonNode offer = issue(recruiter, ALICE, "Fake Role", 100_000, 100_000, 0);

        String reportId = report(token(ALICE), "OFFER", offer.get("offerCode").asText());
        review(reportId, "CONFIRMED_FRAUD", 200);
        mvc.perform(get("/api/verify/" + offer.get("offerCode").asText()))
                .andExpect(jsonPath("$.verificationStatus").value("REJECTED"));
        blacklist(reportId, "ORGANIZATION", 201);
        mvc.perform(auth(get("/api/auth/me"), recruiter)).andExpect(status().isOk());
        mvc.perform(auth(post("/api/offers/issue"), recruiter).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("candidateEmail", BOB, "roleTitle", "Again", "ctcAmount", 100,
                                "fixedAmount", 100, "variableAmount", 0))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Organization is blacklisted"));
    }

    @Test
    void dismissedReportCannotBlacklist() throws Exception {
        String reportId = report(token(BOB), "ORGANIZATION", "nimbus.demo");
        review(reportId, "DISMISSED", 200);
        blacklist(reportId, null, 409);
        review(reportId, "CONFIRMED_FRAUD", 409);
    }
}
