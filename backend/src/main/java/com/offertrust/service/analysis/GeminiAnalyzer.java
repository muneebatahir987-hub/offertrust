package com.offertrust.service.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.offertrust.config.OfferTrustProperties;
import com.offertrust.service.analysis.AnalysisModels.AnalysisInput;
import com.offertrust.service.analysis.AnalysisModels.ProviderResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

/** Gemini provider: {@code POST /v1beta/models/{model}:generateContent} with inline file data and JSON output. */
@Slf4j
@Component
public class GeminiAnalyzer implements OfferAnalyzer {
    public static final String NAME = "gemini";
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";

    private final OfferTrustProperties.Gemini cfg;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GeminiAnalyzer(OfferTrustProperties props, ObjectMapper mapper) {
        this.cfg = props.analysis().gemini();
        this.mapper = mapper;
    }

    @Override public String name() { return NAME; }

    @Override public boolean isEnabled() { return cfg != null && cfg.enabled(); }

    /** Plain text generation (used for AI-drafted Offer Letters). Empty when disabled or on any failure. */
    public Optional<String> complete(String system, String user) {
        if (!isEnabled()) return Optional.empty();
        try {
            ObjectNode body = mapper.createObjectNode();
            body.putObject("systemInstruction").putArray("parts").addObject().put("text", system);
            body.putArray("contents").addObject().put("role", "user").putArray("parts").addObject().put("text", user);
            body.putObject("generationConfig").put("temperature", 0.4);
            HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + cfg.model() + ":generateContent"))
                    .timeout(Duration.ofSeconds(cfg.timeoutSeconds() > 0 ? cfg.timeoutSeconds() : 30))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", cfg.apiKey().trim())
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("Gemini (draft) returned HTTP {}", res.statusCode());
                return Optional.empty();
            }
            String text = mapper.readTree(res.body()).path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
            return text.isBlank() ? Optional.empty() : Optional.of(text.trim());
        } catch (Exception e) {
            log.warn("Gemini (draft) call failed: {}", e.toString());
            return Optional.empty();
        }
    }

    public String model() {
        return cfg.model();
    }

    @Override
    public Optional<ProviderResult> analyze(AnalysisInput in) {
        try {
            ObjectNode body = mapper.createObjectNode();
            body.putObject("systemInstruction").putArray("parts").addObject().put("text", AiPrompt.SYSTEM);
            ArrayNode parts = body.putArray("contents").addObject().put("role", "user").putArray("parts");
            parts.addObject().put("text", AiPrompt.userInstruction(in.fileName(), in.text()));
            parts.addObject().putObject("inline_data")
                    .put("mime_type", in.contentType())
                    .put("data", Base64.getEncoder().encodeToString(in.data()));
            body.putObject("generationConfig").put("responseMimeType", "application/json").put("temperature", 0);

            HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + cfg.model() + ":generateContent"))
                    .timeout(Duration.ofSeconds(cfg.timeoutSeconds() > 0 ? cfg.timeoutSeconds() : 30))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", cfg.apiKey().trim())
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("Gemini returned HTTP {}", res.statusCode());
                return Optional.empty();
            }
            JsonNode root = mapper.readTree(res.body());
            String content = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText(null);
            return AiPrompt.parse(mapper, NAME, cfg.model(), content);
        } catch (Exception e) {
            log.warn("Gemini call failed: {}", e.toString());
            return Optional.empty();
        }
    }
}
