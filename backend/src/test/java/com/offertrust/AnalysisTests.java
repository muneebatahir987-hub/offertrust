package com.offertrust;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offertrust.config.DatabaseUrlResolver;
import com.offertrust.config.OfferTrustProperties;
import com.offertrust.domain.Organization;
import com.offertrust.service.PdfService;
import com.offertrust.service.analysis.*;
import com.offertrust.service.analysis.AnalysisModels.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Plain unit tests for the analysis pipeline and the Adaption AI contract (no Spring context). */
class AnalysisTests {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PdfService pdf = new PdfService();
    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    private static OfferTrustProperties props(String adaptionUrl, String key) {
        return new OfferTrustProperties("s", 24, "*", false, new OfferTrustProperties.Analysis(
                new OfferTrustProperties.Adaption(adaptionUrl, key, "qwen3.8-27b", 5),
                new OfferTrustProperties.Gemini("", "gemini-2.5-flash", 5)));
    }

    private static Organization org(String name, boolean verified) {
        Organization o = new Organization();
        o.setName(name);
        o.setDomain(name.toLowerCase().replace(" ", "") + ".test");
        o.setVerified(verified);
        return o;
    }

    /** Starts a fake Adaption endpoint; captures request bodies + auth headers; replies with the given status/body. */
    private List<String[]> fakeAdaption(int[] statuses, String content) throws Exception {
        List<String[]> calls = new ArrayList<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/chat/completions", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add(new String[]{body, ex.getRequestHeaders().getFirst("Authorization")});
            int status = statuses[Math.min(calls.size() - 1, statuses.length - 1)];
            String reply = status == 200
                    ? mapper.writeValueAsString(mapper.createObjectNode().put("model", "qwen3.8-27b")
                        .set("choices", mapper.createArrayNode().add(mapper.createObjectNode()
                            .set("message", mapper.createObjectNode().put("role", "assistant").put("content", content)))))
                    : "{\"error\":{\"message\":\"bad request\"}}";
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        });
        server.start();
        return calls;
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1";
    }

    @Test
    void heuristicExtractsIndianAndLakhFormats() {
        HeuristicAnalyzer h = new HeuristicAnalyzer();
        ExtractedOffer a = h.extract("Company: Acme Corp\nRole: SDE 1\nCTC: Rs. 12,00,000\nFixed: 10,00,000\nVariable: 2,00,000");
        assertThat(a.company()).isEqualTo("Acme Corp");
        assertThat(a.role()).isEqualTo("SDE 1");
        assertThat(a.ctc()).isEqualByComparingTo("1200000");
        assertThat(a.fixed()).isEqualByComparingTo("1000000");
        assertThat(a.variable()).isEqualByComparingTo("200000");
        assertThat(a.currency()).isEqualTo("INR");

        ExtractedOffer b = h.extract("Designation - Analyst\nCost to Company: 7.5 LPA\nBase salary: $90k");
        assertThat(b.role()).isEqualTo("Analyst");
        assertThat(b.ctc()).isEqualByComparingTo("750000");
        assertThat(b.fixed()).isEqualByComparingTo("90000");
    }

    @Test
    void adaptionIsCalledWithOpenAiCompatibleContractAndWins() throws Exception {
        List<String[]> calls = fakeAdaption(new int[]{200}, """
                ```json
                {"company":"Acme Corp","role":"SDE","currency":"inr","ctc":"12,00,000","fixed":1000000,"variable":200000,
                 "riskScore":50,"signals":["Signature looks pasted"]}
                ```""");
        var adaption = new AdaptionAiAnalyzer(props(baseUrl(), "pt_live_test"), mapper);
        var service = new OfferAnalysisService(adaption, new GeminiAnalyzer(props(baseUrl(), ""), mapper), new HeuristicAnalyzer(), pdf);

        byte[] letter = pdf.render("Offer", List.of("Company: Acme Corp", "Role: SDE"));
        OfferAnalysisService.Analysis a = service.analyze(letter, "application/pdf", "offer.pdf");

        assertThat(a.provider()).isEqualTo("adaption-ai");
        assertThat(a.extracted().ctc()).isEqualByComparingTo("1200000");
        assertThat(a.extracted().currency()).isEqualTo("INR");
        assertThat(calls).hasSize(1);
        assertThat(calls.get(0)[1]).isEqualTo("Bearer pt_live_test");
        JsonNode req = mapper.readTree(calls.get(0)[0]);
        assertThat(req.get("model").asText()).isEqualTo("qwen3.8-27b");
        assertThat(req.at("/response_format/type").asText()).isEqualTo("json_object");
        assertThat(req.at("/messages/0/role").asText()).isEqualTo("system");
        assertThat(req.at("/messages/1/content/0/text").asText()).contains("Company: Acme Corp");
        assertThat(req.at("/messages/1/content").size()).isEqualTo(1); // text PDF -> no file part

        FraudAssessment fa = service.assess(a, null, null, org("Acme Corp", true),
                a.extracted().ctc(), a.extracted().fixed(), a.extracted().variable());
        assertThat(fa.score()).isEqualTo(20); // 50 * 0.4
        assertThat(fa.signals()).contains("[Adaption AI] Signature looks pasted");
    }

    @Test
    void adaptionSendsImagesAsDataUrlAndRetriesWithoutJsonMode() throws Exception {
        List<String[]> calls = fakeAdaption(new int[]{400, 200}, "{\"company\":null,\"riskScore\":0,\"signals\":[]}");
        var adaption = new AdaptionAiAnalyzer(props(baseUrl(), ""), mapper);
        Optional<ProviderResult> r = adaption.analyze(new AnalysisInput(new byte[]{1, 2, 3}, "image/png", "scan.png", ""));
        assertThat(r).isPresent();
        assertThat(calls).hasSize(2);
        assertThat(calls.get(0)[1]).isNull(); // URL-only config: no auth header
        assertThat(mapper.readTree(calls.get(0)[0]).has("response_format")).isTrue();
        JsonNode retry = mapper.readTree(calls.get(1)[0]);
        assertThat(retry.has("response_format")).isFalse();
        assertThat(retry.at("/messages/1/content/1/type").asText()).isEqualTo("image_url");
        assertThat(retry.at("/messages/1/content/1/image_url/url").asText()).startsWith("data:image/png;base64,");
    }

    @Test
    void letterDraftUsesAdaptionAndStripsMarkdown() throws Exception {
        List<String[]> calls = fakeAdaption(new int[]{200}, "**Dear Alice,**\n\n# Offer\nWelcome to Acme.\n\n\n\nSincerely,\nRiya");
        var drafts = new LetterDraftService(new AdaptionAiAnalyzer(props(baseUrl(), "k"), mapper),
                new GeminiAnalyzer(props(null, ""), mapper));
        var recruiter = new com.offertrust.domain.User();
        recruiter.setFullName("Riya Sharma");
        recruiter.setEmail("recruiter@acme.demo");
        var r = new com.offertrust.web.dto.Dtos.DraftLetterRequest("alice@student.demo", "SDE",
                new BigDecimal("100"), new BigDecimal("80"), new BigDecimal("20"), "INR", null, null, null, null);

        var res = drafts.draft(recruiter, org("Acme Corp", true), "Alice", r);
        assertThat(res.provider()).isEqualTo("adaption-ai");
        assertThat(res.text()).isEqualTo("Dear Alice,\n\nOffer\nWelcome to Acme.\n\nSincerely,\nRiya");
        JsonNode req = mapper.readTree(calls.get(0)[0]);
        assertThat(req.has("response_format")).isFalse();
        assertThat(req.at("/messages/1/content").asText()).contains("Candidate name: Alice", "Annual CTC: 100 INR");
    }

    @Test
    void adaptionFailureFallsBackToHeuristic() throws Exception {
        fakeAdaption(new int[]{500}, "");
        var service = new OfferAnalysisService(new AdaptionAiAnalyzer(props(baseUrl(), "k"), mapper),
                new GeminiAnalyzer(props(null, ""), mapper), new HeuristicAnalyzer(), pdf);
        var a = service.analyze(pdf.render("Offer", List.of("Company: Nimbus Labs", "CTC: 100000")), "application/pdf", "x.pdf");
        assertThat(a.provider()).isEqualTo("heuristic");
        assertThat(a.extracted().company()).isEqualTo("Nimbus Labs");
    }

    @Test
    void adaptionDisabledWithoutKeyOrUrl() {
        assertThat(new AdaptionAiAnalyzer(props("", ""), mapper).isEnabled()).isFalse();
        assertThat(new AdaptionAiAnalyzer(props("", "key"), mapper).isEnabled()).isTrue();
        assertThat(props("", "key").analysis().adaption().effectiveUrl()).isEqualTo("https://api.prod.adaptionlabs.ai/api/v1");
    }

    @Test
    void scoringRules() {
        var service = new OfferAnalysisService(new AdaptionAiAnalyzer(props("", ""), mapper),
                new GeminiAnalyzer(props("", ""), mapper), new HeuristicAnalyzer(), pdf);
        var a = service.analyze(pdf.render("x", List.of("Company: Someone Else Pvt Ltd")), "application/pdf", "x.pdf");
        FraudAssessment fa = service.assess(a, "OT-2026-AAAAAA", null, org("Acme Corp", false),
                new BigDecimal("100"), new BigDecimal("50"), new BigDecimal("10"));
        // 60 duplicate hash + 25 mismatch + 15 unverified + 15 company mismatch = 115 -> capped
        assertThat(fa.score()).isEqualTo(100);
        assertThat(fa.signals()).hasSize(4);
    }

    @Test
    void databaseUrlTranslation() {
        String[] p = DatabaseUrlResolver.toJdbc("postgres://u%40x:p%3Ass@db.example.com/offertrust?sslmode=require");
        assertThat(p[0]).isEqualTo("jdbc:postgresql://db.example.com:5432/offertrust?sslmode=require");
        assertThat(p[1]).isEqualTo("u@x");
        assertThat(p[2]).isEqualTo("p:ss");
        assertThat(DatabaseUrlResolver.toJdbc("jdbc:postgresql://h/db")[0]).isEqualTo("jdbc:postgresql://h/db");
    }
}
