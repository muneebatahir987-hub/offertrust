package com.offertrust.service.analysis;

import com.offertrust.domain.Organization;
import com.offertrust.service.PdfService;
import com.offertrust.service.analysis.AnalysisModels.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Pluggable Offer Letter analysis pipeline (spec §4A, docs/api/offer-analysis-contract.md).
 *
 * <ol>
 *   <li>Adaption AI, when configured.</li>
 *   <li>Gemini, when configured.</li>
 *   <li>Deterministic PDFBox + regex heuristics (always runs; also fills any field an AI provider left null).</li>
 * </ol>
 * The fraud score is then computed by {@link #assess}: deterministic rule points + 40% of the AI provider's riskScore,
 * capped at 100.
 */
@Slf4j
@Service
public class OfferAnalysisService {
    public static final int DUPLICATE_HASH_POINTS = 60;
    public static final int DUPLICATE_OFFER_POINTS = 30;
    public static final int COMPENSATION_MISMATCH_POINTS = 25;
    public static final int ORGANIZATION_UNVERIFIED_POINTS = 15;
    public static final int COMPANY_MISMATCH_POINTS = 15;
    public static final double AI_RISK_WEIGHT = 0.4;

    private final List<OfferAnalyzer> aiProviders;
    private final HeuristicAnalyzer heuristic;
    private final PdfService pdf;

    public OfferAnalysisService(AdaptionAiAnalyzer adaption, GeminiAnalyzer gemini, HeuristicAnalyzer heuristic, PdfService pdf) {
        this.aiProviders = List.of(adaption, gemini);
        this.heuristic = heuristic;
        this.pdf = pdf;
    }

    /** The analysis result plus what the heuristic pass found, so text-based rule signals are never lost. */
    public record Analysis(ProviderResult primary, ProviderResult heuristic, ExtractedOffer extracted) {
        public String provider() { return primary.provider(); }
    }

    public Analysis analyze(byte[] data, String contentType, String fileName) {
        AnalysisInput input = new AnalysisInput(data, contentType, fileName, pdf.extractText(data, contentType));
        ProviderResult heur = heuristic.analyze(input).orElseThrow();
        for (OfferAnalyzer p : aiProviders) {
            if (!p.isEnabled()) continue;
            Optional<ProviderResult> r = p.analyze(input);
            if (r.isPresent()) {
                log.info("Offer Letter '{}' analyzed by {}", fileName, p.name());
                return new Analysis(r.get(), heur, r.get().extracted().orElse(heur.extracted()));
            }
            log.info("Provider {} unavailable for '{}', falling through", p.name(), fileName);
        }
        return new Analysis(heur, heur, heur.extracted());
    }

    public List<String> enabledProviders() {
        List<String> names = new ArrayList<>();
        for (OfferAnalyzer p : aiProviders) if (p.isEnabled()) names.add(p.name());
        names.add(heuristic.name());
        return names;
    }

    /**
     * @param duplicateHashOfferCode offer code whose letter has the identical SHA-256 (null if none)
     * @param duplicateOfferCode     offer code of an existing VERIFIED/PENDING offer for the same candidate+org+role (null if none)
     */
    public FraudAssessment assess(Analysis a, String duplicateHashOfferCode, String duplicateOfferCode,
                                  Organization org, BigDecimal ctc, BigDecimal fixed, BigDecimal variable) {
        int score = 0;
        List<String> signals = new ArrayList<>();

        if (duplicateHashOfferCode != null) {
            score += DUPLICATE_HASH_POINTS;
            signals.add("Identical file (same SHA-256) is already registered as offer " + duplicateHashOfferCode);
        } else if (duplicateOfferCode != null) {
            score += DUPLICATE_OFFER_POINTS;
            signals.add("Candidate already has a verified or pending offer for this organization and role (" + duplicateOfferCode + ")");
        }
        if (ctc != null && fixed != null && variable != null && ctc.signum() > 0) {
            BigDecimal diff = fixed.add(variable).subtract(ctc).abs();
            if (diff.compareTo(ctc.multiply(BigDecimal.valueOf(0.01))) > 0) {
                score += COMPENSATION_MISMATCH_POINTS;
                signals.add("Fixed (" + plain(fixed) + ") + variable (" + plain(variable) + ") does not match CTC (" + plain(ctc) + ")");
            }
        }
        if (org == null || !org.isVerified() || org.isBlacklisted()) {
            score += ORGANIZATION_UNVERIFIED_POINTS;
            signals.add(org == null ? "Issuing organization is missing"
                    : org.isBlacklisted() ? "Issuing organization is blacklisted"
                    : "Issuing organization is not verified on OfferTrust");
        }
        String company = a.extracted().company();
        if (org != null && company != null && !companyMatches(company, org.getName())) {
            score += COMPANY_MISMATCH_POINTS;
            signals.add("Letter names '" + company + "' but was submitted for '" + org.getName() + "'");
        }
        for (String s : a.heuristic().signals()) {
            score += HeuristicAnalyzer.pointsFor(s);
            signals.add(s);
        }
        ProviderResult p = a.primary();
        if (!HeuristicAnalyzer.NAME.equals(p.provider())) {
            String label = AdaptionAiAnalyzer.NAME.equals(p.provider()) ? "Adaption AI" : "Gemini";
            if (p.riskScore() != null) {
                score += (int) Math.round(p.riskScore() * AI_RISK_WEIGHT);
                if (p.riskScore() > 0) signals.add("[" + label + "] risk score " + p.riskScore() + "/100");
            }
            for (String s : p.signals()) signals.add("[" + label + "] " + s);
        }
        return new FraudAssessment(Math.min(100, score), signals);
    }

    static boolean companyMatches(String extracted, String orgName) {
        String a = norm(extracted), b = norm(orgName);
        if (a.isEmpty() || b.isEmpty()) return true;
        if (a.contains(b) || b.contains(a)) return true;
        String firstB = orgName.trim().split("\\s+")[0].toLowerCase().replaceAll("[^a-z0-9]", "");
        return firstB.length() >= 3 && a.contains(firstB);
    }

    private static String norm(String s) {
        return s.toLowerCase()
                .replaceAll("\\b(pvt|private|ltd|limited|inc|llc|llp|corp|corporation|co|company|technologies|labs?)\\b", "")
                .replaceAll("[^a-z0-9]", "");
    }

    private static String plain(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }
}
