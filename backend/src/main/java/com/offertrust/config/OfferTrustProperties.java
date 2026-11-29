package com.offertrust.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "offertrust")
public record OfferTrustProperties(
        String jwtSecret,
        long jwtTtlHours,
        String corsAllowedOrigins,
        boolean seedDemoData,
        Analysis analysis) {

    public record Analysis(Adaption adaption, Gemini gemini) {}

    /**
     * Adaption AI (OpenAI-compatible Chat Completions API).
     * Enabled when an API key OR an explicit URL is configured; the URL defaults to the public Adaption endpoint.
     */
    public record Adaption(String url, String apiKey, String model, int timeoutSeconds) {
        public static final String DEFAULT_URL = "https://api.prod.adaptionlabs.ai/api/v1";

        public boolean enabled() {
            return notBlank(apiKey) || notBlank(url);
        }

        public String effectiveUrl() {
            String u = notBlank(url) ? url.trim() : DEFAULT_URL;
            return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
        }
    }

    public record Gemini(String apiKey, String model, int timeoutSeconds) {
        public boolean enabled() {
            return notBlank(apiKey);
        }
    }

    static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
