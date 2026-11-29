package com.offertrust.service.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offertrust.service.analysis.AnalysisModels.ExtractedOffer;
import com.offertrust.service.analysis.AnalysisModels.ProviderResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Shared prompt + response parsing for LLM providers (Adaption AI, Gemini). */
final class AiPrompt {
    private AiPrompt() {}

    static final int MAX_TEXT_CHARS = 15_000;

    static final String SYSTEM = """
            You are a document-forensics assistant for OfferTrust, a recruitment offer verification platform.
            Extract the key fields from an employment or internship Offer Letter and flag fraud signals.
            Respond with ONLY a JSON object, no prose, using exactly these keys:
            {
              "company":  string or null   (issuing organization name),
              "role":     string or null   (job / internship title),
              "currency": string or null   (ISO 4217 code, e.g. "INR", "USD"),
              "ctc":      number or null   (annual total cost-to-company as a full number, e.g. 1200000 not "12 LPA"),
              "fixed":    number or null   (annual fixed/base component),
              "variable": number or null   (annual variable/bonus component),
              "riskScore": integer 0-100   (likelihood the letter is fraudulent or tampered),
              "signals":  array of short strings explaining any risk (empty array if none)
            }
            Typical fraud signals: asking the candidate to pay a fee or deposit, free webmail sender domains,
            mismatched or impossible dates, compensation components that do not add up, missing company identifiers,
            inconsistent fonts/formatting or visible editing, unrealistic pay for the role, pressure tactics.
            """;

    static String userInstruction(String fileName, String text) {
        StringBuilder sb = new StringBuilder("Analyze this Offer Letter (file: ").append(fileName).append(").");
        if (text != null && !text.isBlank()) {
            String t = text.length() > MAX_TEXT_CHARS ? text.substring(0, MAX_TEXT_CHARS) : text;
            sb.append("\n\nExtracted text:\n\"\"\"\n").append(t).append("\n\"\"\"");
        }
        return sb.toString();
    }

    /** Parses the model's JSON answer (tolerates ```json fences and leading prose). */
    static Optional<ProviderResult> parse(ObjectMapper mapper, String provider, String model, String content) {
        if (content == null || content.isBlank()) return Optional.empty();
        String json = content.trim();
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start < 0 || end <= start) return Optional.empty();
        json = json.substring(start, end + 1);
        try {
            JsonNode n = mapper.readTree(json);
            ExtractedOffer ex = new ExtractedOffer(text(n, "company"), text(n, "role"),
                    upper(text(n, "currency")), num(n, "ctc"), num(n, "fixed"), num(n, "variable"));
            Integer risk = null;
            if (n.hasNonNull("riskScore")) {
                BigDecimal r = num(n, "riskScore");
                if (r != null) risk = Math.max(0, Math.min(100, r.intValue()));
            }
            List<String> signals = new ArrayList<>();
            if (n.path("signals").isArray()) {
                n.path("signals").forEach(s -> {
                    String v = s.isTextual() ? s.asText() : s.toString();
                    if (!v.isBlank()) signals.add(v.length() > 300 ? v.substring(0, 300) : v);
                });
            }
            return Optional.of(new ProviderResult(provider, model, ex, risk, signals.size() > 10 ? signals.subList(0, 10) : signals));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) return null;
        String s = v.asText().trim();
        return s.isEmpty() || s.equalsIgnoreCase("null") ? null : s;
    }

    private static String upper(String s) {
        return s == null ? null : s.toUpperCase();
    }

    private static BigDecimal num(JsonNode n, String field) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) return null;
        if (v.isNumber()) return v.decimalValue();
        String s = v.asText().replaceAll("[^0-9.]", "");
        if (s.isEmpty()) return null;
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
