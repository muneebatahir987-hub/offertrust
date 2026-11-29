package com.offertrust;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthTests extends TestSupport {

    @Test
    void demoAccountsCanLoginAndReadProfile() throws Exception {
        for (String email : new String[]{COORDINATOR, ACME, NIMBUS, ALICE, BOB}) {
            mvc.perform(auth(get("/api/auth/me"), token(email)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(email));
        }
        mvc.perform(auth(get("/api/auth/me"), token(ACME)))
                .andExpect(jsonPath("$.role").value("RECRUITER"))
                .andExpect(jsonPath("$.organizationName").value("Acme Corp"))
                .andExpect(jsonPath("$.organizationVerified").value(true));
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", ALICE, "password", "nope-nope"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointsRequireToken() throws Exception {
        mvc.perform(get("/api/offers/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/offers/mine").header("Authorization", "Bearer garbage")).andExpect(status().isUnauthorized());
    }

    @Test
    void roleIsEnforced() throws Exception {
        mvc.perform(auth(get("/api/offers/mine"), token(ACME))).andExpect(status().isForbidden());
        mvc.perform(auth(get("/api/ledger/entries"), token(ALICE))).andExpect(status().isForbidden());
    }

    @Test
    void recruiterEmailMustMatchOrganizationDomain() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", unique("x") + "@gmail.com", "password", "Password123",
                                "fullName", "Fake HR", "role", "RECRUITER",
                                "organizationName", "Totally Real Inc", "organizationDomain", "totallyreal.example"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void recruiterCanRegisterNewUnverifiedOrganizationButCannotIssue() throws Exception {
        String domain = unique("new") + ".example";
        JsonNode res = read(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "hr@" + domain, "password", "Password123",
                                "fullName", "New HR", "role", "RECRUITER",
                                "organizationName", "New Org", "organizationDomain", domain))))
                .andExpect(status().isCreated()).andReturn());
        assertThat(res.at("/user/organizationVerified").asBoolean()).isFalse();

        mvc.perform(auth(post("/api/offers/issue"), res.get("token").asText()).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("candidateEmail", ALICE, "roleTitle", "SDE", "ctcAmount", 100,
                                "fixedAmount", 100, "variableAmount", 0))))
                .andExpect(status().isForbidden());
    }

    @Test
    void coordinatorCannotSelfRegister() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", unique("c") + "@x.example", "password", "Password123",
                                "fullName", "Wannabe", "role", "COORDINATOR"))))
                .andExpect(status().isForbidden());
    }
}
