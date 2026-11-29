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

/** Role-checked login, "organization not listed" uploads, AI letter drafting and letter bodies in issued PDFs. */
class NewFeatureTests extends TestSupport {
    @Autowired PdfService pdf;

    private org.springframework.test.web.servlet.ResultActions login(String email, String role) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("email", email, "password", "Demo@1234"));
        if (role != null) body.put("role", role);
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    @Test
    void loginWithRoleIsCheckedAgainstTheAccount() throws Exception {
        login(ALICE, "CANDIDATE").andExpect(status().isOk());
        login(ALICE, null).andExpect(status().isOk());
        login(ALICE, "RECRUITER").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("This account is registered as a Candidate. Choose \"Candidate\" to sign in."));
        login(COORDINATOR, "COORDINATOR").andExpect(status().isOk());
    }

    @Test
    void candidateCanUploadForAnUnlistedOrganization() throws Exception {
        String cand = newCandidate(unique("nl") + "@student.example");
        String domain = unique("startup") + ".io";
        byte[] letter = pdf.render("Offer", List.of("Company: Tiny Startup", "Role: Intern", "CTC: 300000 INR"));

        JsonNode up = read(mvc.perform(auth(multipart("/api/offers/upload")
                        .file(new MockMultipartFile("file", "l.pdf", "application/pdf", letter))
                        .param("organizationName", "Tiny Startup")
                        .param("organizationDomain", "https://www." + domain + "/careers"), cand))
                .andExpect(status().isCreated()).andReturn());
        assertThat(up.get("organizationName").asText()).isEqualTo("Tiny Startup");
        assertThat(up.get("organizationVerified").asBoolean()).isFalse();
        assertThat(up.at("/letter/fraudSignals").toString()).contains("not verified");

        JsonNode orgs = read(mvc.perform(get("/api/organizations")).andReturn());
        long matches = 0;
        for (JsonNode o : orgs) if (o.get("domain").asText().equals(domain)) matches++;
        assertThat(matches).isEqualTo(1);

        // same domain again reuses the organization
        JsonNode again = read(mvc.perform(auth(multipart("/api/offers/upload")
                        .file(new MockMultipartFile("file", "l2.pdf", "application/pdf", pdf.render("x", List.of("other"))))
                        .param("organizationName", "Tiny Startup Pvt Ltd")
                        .param("organizationDomain", domain), cand))
                .andExpect(status().isCreated()).andReturn());
        assertThat(again.get("organizationId").asText()).isEqualTo(up.get("organizationId").asText());

        mvc.perform(auth(multipart("/api/offers/upload")
                        .file(new MockMultipartFile("file", "l3.pdf", "application/pdf", letter))
                        .param("organizationName", "Bad").param("organizationDomain", "not a domain"), cand))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(multipart("/api/offers/upload")
                        .file(new MockMultipartFile("file", "l4.pdf", "application/pdf", letter)), cand))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Select the issuing Organization, or enter its name and website domain"));
    }

    @Test
    void recruiterGetsTemplateDraftWhenNoAiConfigured() throws Exception {
        Map<String, Object> body = Map.of("candidateEmail", ALICE, "roleTitle", "Cloud Engineer",
                "ctcAmount", 1_500_000, "fixedAmount", 1_300_000, "variableAmount", 200_000,
                "joiningDate", "2027-01-10", "location", "Bengaluru");
        JsonNode draft = read(mvc.perform(auth(post("/api/offers/draft-letter"), token(ACME))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isOk()).andReturn());
        assertThat(draft.get("provider").asText()).isEqualTo("template");
        String text = draft.get("text").asText();
        assertThat(text).contains("Dear Alice Fernandes", "Cloud Engineer", "Acme Corp", "1500000 INR", "10 January 2027", "Bengaluru");
        assertThat(text).contains("never ask you to pay");

        mvc.perform(auth(post("/api/offers/draft-letter"), token(ALICE))
                .contentType(MediaType.APPLICATION_JSON).content(json(body))).andExpect(status().isForbidden());
    }

    @Test
    void issuedLetterContainsEditedBodyAndStaysMachineReadable() throws Exception {
        String body = "Dear Bob,\n\nWe are thrilled to welcome you as a Site Reliability Engineer. " + "Long sentence. ".repeat(300)
                + "\n\nSincerely,\nRiya Sharma";
        JsonNode offer = read(mvc.perform(auth(post("/api/offers/issue"), token(ACME)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("candidateEmail", BOB, "roleTitle", "SRE", "ctcAmount", 900_000,
                                "fixedAmount", 800_000, "variableAmount", 100_000, "letterBody", body))))
                .andExpect(status().isCreated()).andReturn());

        byte[] file = mvc.perform(auth(get("/api/offers/letters/" + offer.at("/letter/id").asText() + "/file"), token(BOB)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String text = pdf.extractText(file, "application/pdf");
        assertThat(text).contains("Offer of Employment - Acme Corp", offer.get("offerCode").asText(),
                "CTC: 900000", "We are thrilled to welcome you", "Riya Sharma");
        try (var doc = org.apache.pdfbox.Loader.loadPDF(file)) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(1);
        }
    }
}
