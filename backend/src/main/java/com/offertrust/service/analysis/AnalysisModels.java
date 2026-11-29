package com.offertrust.service.analysis;

import java.math.BigDecimal;
import java.util.List;

/** Value types shared by the Offer Letter analysis pipeline (see docs/api/offer-analysis-contract.md). */
public final class AnalysisModels {
    private AnalysisModels() {}

    /** What every analyzer receives. {@code text} is the PDFBox-extracted text ("" for images / scanned PDFs). */
    public record AnalysisInput(byte[] data, String contentType, String fileName, String text) {}

    /** Fields extracted from an Offer Letter. Any field may be null when it could not be found. */
    public record ExtractedOffer(String company, String role, String currency,
                                 BigDecimal ctc, BigDecimal fixed, BigDecimal variable) {
        public static final ExtractedOffer EMPTY = new ExtractedOffer(null, null, null, null, null, null);

        /** Fills this record's null fields from {@code other}. */
        public ExtractedOffer orElse(ExtractedOffer other) {
            if (other == null) return this;
            return new ExtractedOffer(
                    company != null ? company : other.company,
                    role != null ? role : other.role,
                    currency != null ? currency : other.currency,
                    ctc != null ? ctc : other.ctc,
                    fixed != null ? fixed : other.fixed,
                    variable != null ? variable : other.variable);
        }
    }

    /**
     * One analyzer's output.
     * @param provider   "adaption-ai" | "gemini" | "heuristic"
     * @param riskScore  the provider's own 0-100 tampering/fraud likelihood (null when it offers none)
     * @param signals    human-readable reasons
     */
    public record ProviderResult(String provider, String model, ExtractedOffer extracted, Integer riskScore,
                                 List<String> signals) {}

    /** Final, persisted fraud assessment for an Offer Letter. */
    public record FraudAssessment(int score, List<String> signals) {}
}
