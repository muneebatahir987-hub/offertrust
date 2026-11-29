package com.offertrust;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offertrust.config.DataSeeder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class TestSupport {
    public static final String COORDINATOR = "coordinator@offertrust.demo";
    public static final String ACME = "recruiter@acme.demo";
    public static final String NIMBUS = "recruiter@nimbus.demo";
    public static final String ALICE = "alice@student.demo";
    public static final String BOB = "bob@student.demo";

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper mapper;

    protected String token(String email) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", DataSeeder.DEMO_PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        return read(r).get("token").asText();
    }

    protected static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Registers a fresh Candidate and returns its token. */
    protected String newCandidate(String email) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", "Password123", "fullName", "Test Candidate",
                                "role", "CANDIDATE"))))
                .andExpect(status().isCreated()).andReturn();
        return read(r).get("token").asText();
    }

    /** Creates a verified Organization (as Coordinator) plus a Recruiter in it; returns the Recruiter's token. */
    protected String newRecruiterInVerifiedOrg(String domain) throws Exception {
        MvcResult org = mvc.perform(auth(post("/api/organizations"), token(COORDINATOR)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "Org " + domain, "domain", domain, "type", "EMPLOYER"))))
                .andExpect(status().isCreated()).andReturn();
        String orgId = read(org).get("id").asText();
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "hr@" + domain, "password", "Password123", "fullName", "HR " + domain,
                                "role", "RECRUITER", "organizationId", orgId))))
                .andExpect(status().isCreated()).andReturn();
        return read(r).get("token").asText();
    }

    protected JsonNode issue(String recruiterToken, String candidateEmail, String role, long ctc, long fixed, long variable) throws Exception {
        MvcResult r = mvc.perform(auth(post("/api/offers/issue"), recruiterToken).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("candidateEmail", candidateEmail, "roleTitle", role, "ctcAmount", ctc,
                                "fixedAmount", fixed, "variableAmount", variable))))
                .andExpect(status().isCreated()).andReturn();
        return read(r);
    }

    protected static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token);
    }

    protected String json(Object o) throws Exception {
        return mapper.writeValueAsString(o);
    }

    protected JsonNode read(MvcResult r) throws Exception {
        return mapper.readTree(r.getResponse().getContentAsByteArray());
    }
}
