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

/**
 * Adaption AI provider: OpenAI-compatible {@code POST {ADAPTION_AI_URL}/chat/completions}.
 * <ul>
 *   <li>Text PDFs: the PDFBox-extracted text is sent as a text part (cheapest, works with every model).</li>
 *   <li>Images (PNG/JPEG): sent as an {@code image_url} data-URL part (requires a vision model, e.g. qwen3.8-27b).</li>
 *   <li>Scanned PDFs (no text layer): sent as a {@code file} part with an inline data URL.</li>
 * </ul>
 * Requests {@code response_format: json_object}; if the endpoint rejects that with HTTP 400 the call is retried once without it.
 */
@Slf4j
@Component
public class AdaptionAiAnalyzer implements OfferAnalyzer {
    public static final String NAME = "adaption-ai";
    /** Generous budget: reasoning models count hidden "thinking" tokens against max_tokens. */
    static final int MAX_TOKENS = 4000;

    private final OfferTrustProperties.Adaption cfg;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public AdaptionAiAnalyzer(OfferTrustProperties props, ObjectMapper mapper) {
        this.cfg = props.analysis().adaption();
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override public String name() { return NAME; }

    @Override public boolean isEnabled() { return cfg != null && cfg.enabled(); }

    @Override
    public Optional<ProviderResult> analyze(AnalysisInput in) {
        try {
            HttpResponse<String> res = send(buildBody(in, true));
            if (res.statusCode() == 400) {
                log.info("Adaption AI rejected response_format/reasoning_effort, retrying without them");
                res = send(buildBody(in, false));
            }
            if (res.statusCode() / 100 != 2) {
                log.warn("Adaption AI returned HTTP {}: {}", res.statusCode(), abbreviate(res.body()));
                return Optional.empty();
            }
            JsonNode root = mapper.readTree(res.body());
            String content = root.path("choices").path(0).path("message").path("content").asText(null);
            if ((content == null || content.isBlank()) && "length".equals(root.path("choices").path(0).path("finish_reason").asText())) {
                // The model spent the whole budget thinking: answer again without hidden reasoning.
                log.info("Adaption AI used its token budget on reasoning; retrying with reasoning_effort=none");
                ObjectNode retry = (ObjectNode) mapper.readTree(buildBody(in, true));
                retry.put("reasoning_effort", "none");
                res = send(mapper.writeValueAsString(retry));
                if (res.statusCode() / 100 == 2) {
                    root = mapper.readTree(res.body());
                    content = root.path("choices").path(0).path("message").path("content").asText(null);
                }
            }
            if (content == null || content.isBlank()) {
                log.warn("Adaption AI returned no content (finish_reason={})", root.path("choices").path(0).path("finish_reason").asText());
                return Optional.empty();
            }
            String model = root.path("model").asText(cfg.model());
            Optional<ProviderResult> parsed = AiPrompt.parse(mapper, NAME, model, content);
            if (parsed.isEmpty()) log.warn("Adaption AI returned unparseable content: {}", abbreviate(content));
            return parsed;
        } catch (Exception e) {
            log.warn("Adaption AI call failed: {}", e.toString());
            return Optional.empty();
        }
    }

    /** Plain text generation (used for AI-drafted Offer Letters). Empty when disabled or on any failure. */
    public Optional<String> complete(String system, String user, int maxTokens) {
        if (!isEnabled()) return Optional.empty();
        try {
            ObjectNode body = mapper.createObjectNode();
            body.put("model", cfg.model());
            body.put("temperature", 0.4);
            body.put("max_tokens", maxTokens);
            // Writing a letter needs no hidden reasoning; "low" can still exhaust the budget and return nothing.
            body.put("reasoning_effort", "none");
            ArrayNode messages = body.putArray("messages");
            messages.addObject().put("role", "system").put("content", system);
            messages.addObject().put("role", "user").put("content", user);
            HttpResponse<String> res = send(mapper.writeValueAsString(body));
            if (res.statusCode() == 400) {
                body.remove("reasoning_effort");
                res = send(mapper.writeValueAsString(body));
            }
            if (res.statusCode() / 100 != 2) {
                log.warn("Adaption AI (draft) returned HTTP {}: {}", res.statusCode(), abbreviate(res.body()));
                return Optional.empty();
            }
            JsonNode choice = mapper.readTree(res.body()).path("choices").path(0);
            String content = choice.path("message").path("content").asText("");
            if (content.isBlank()) {
                log.warn("Adaption AI (draft) returned no content (finish_reason={})", choice.path("finish_reason").asText());
                return Optional.empty();
            }
            return Optional.of(content.trim());
        } catch (Exception e) {
            log.warn("Adaption AI (draft) call failed: {}", e.toString());
            return Optional.empty();
        }
    }

    public String model() {
        return cfg.model();
    }

    private HttpResponse<String> send(String body) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(cfg.effectiveUrl() + "/chat/completions"))
                .timeout(Duration.ofSeconds(cfg.timeoutSeconds() > 0 ? cfg.timeoutSeconds() : 30))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (cfg.apiKey() != null && !cfg.apiKey().isBlank()) {
            req.header("Authorization", "Bearer " + cfg.apiKey().trim());
        }
        return http.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * @param strict true on the first attempt: JSON mode + low reasoning effort. Reasoning models (e.g. qwen3.8)
     *               otherwise spend the whole token budget "thinking" and return empty content. The retry after an
     *               HTTP 400 drops both optional fields for endpoints/models that don't support them.
     */
    String buildBody(AnalysisInput in, boolean strict) throws Exception {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", cfg.model());
        body.put("temperature", 0);
        body.put("max_tokens", MAX_TOKENS);
        if (strict) {
            body.putObject("response_format").put("type", "json_object");
            body.put("reasoning_effort", "low");
        }

        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", AiPrompt.SYSTEM);
        ObjectNode user = messages.addObject().put("role", "user");
        ArrayNode content = user.putArray("content");
        content.addObject().put("type", "text").put("text", AiPrompt.userInstruction(in.fileName(), in.text()));

        boolean hasText = in.text() != null && !in.text().isBlank();
        String ct = in.contentType() == null ? "" : in.contentType().toLowerCase();
        String dataUrl = "data:" + ct + ";base64," + Base64.getEncoder().encodeToString(in.data());
        if (ct.startsWith("image/")) {
            content.addObject().put("type", "image_url").putObject("image_url").put("url", dataUrl);
        } else if (!hasText) {
            content.addObject().put("type", "file").putObject("file")
                    .put("filename", in.fileName()).put("file_data", dataUrl);
        }
        return mapper.writeValueAsString(body);
    }

    private static String abbreviate(String s) {
        if (s == null) return "null";
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }
}
