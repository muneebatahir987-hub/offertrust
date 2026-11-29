package com.offertrust.service.analysis;

import com.offertrust.service.analysis.AnalysisModels.AnalysisInput;
import com.offertrust.service.analysis.AnalysisModels.ExtractedOffer;
import com.offertrust.service.analysis.AnalysisModels.ProviderResult;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Deterministic fallback: regex extraction over PDFBox text. Always enabled, never calls the network. */
@Component
public class HeuristicAnalyzer implements OfferAnalyzer {
    public static final String NAME = "heuristic";

    private static final String AMOUNT =
            "(?:INR|Rs\\.?|₹|USD|US\\$|\\$|EUR|€|GBP|£)?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*(LPA|lakhs?|lacs?|L|crores?|cr|k)?\\b";
    private static final Pattern CTC = Pattern.compile(
            "(?i)(?:annual\\s+)?(?:CTC|cost\\s+to\\s+(?:the\\s+)?company|total\\s+(?:annual\\s+)?(?:compensation|package))[^0-9\\n]{0,30}?" + AMOUNT);
    private static final Pattern FIXED = Pattern.compile(
            "(?i)(?:fixed(?:\\s+(?:pay|component|salary|compensation))?|base\\s+(?:salary|pay))[^0-9\\n]{0,30}?" + AMOUNT);
    private static final Pattern VARIABLE = Pattern.compile(
            "(?i)(?:variable(?:\\s+(?:pay|component|bonus))?|performance\\s+bonus)[^0-9\\n]{0,30}?" + AMOUNT);
    private static final Pattern ROLE = Pattern.compile(
            "(?im)^\\s*(?:role|position|designation|job\\s+title)\\s*[:\\-]\\s*(.+?)\\s*$");
    private static final Pattern COMPANY = Pattern.compile(
            "(?im)^\\s*(?:company|organi[sz]ation|employer)\\s*[:\\-]\\s*(.+?)\\s*$");
    private static final Pattern PAYMENT_REQUEST = Pattern.compile(
            "(?i)(registration\\s+fee|security\\s+deposit|processing\\s+fee|refundable\\s+(?:amount|deposit)|training\\s+fee|pay\\s+(?:an?\\s+)?(?:amount|fee))");
    private static final Pattern FREE_MAIL = Pattern.compile(
            "(?i)[a-z0-9._%+-]+@(gmail|yahoo|outlook|hotmail|rediffmail|proton(?:mail)?)\\.[a-z.]+");

    @Override public String name() { return NAME; }

    @Override public boolean isEnabled() { return true; }

    @Override
    public Optional<ProviderResult> analyze(AnalysisInput in) {
        String text = in.text() == null ? "" : in.text();
        List<String> signals = new ArrayList<>();
        if (!text.isBlank()) {
            if (PAYMENT_REQUEST.matcher(text).find()) signals.add("Letter asks the candidate to pay a fee or deposit");
            if (FREE_MAIL.matcher(text).find()) signals.add("Letter uses a free webmail address for the issuer");
        }
        return Optional.of(new ProviderResult(NAME, "pdfbox-regex", extract(text), null, signals));
    }

    public ExtractedOffer extract(String text) {
        if (text == null || text.isBlank()) return ExtractedOffer.EMPTY;
        return new ExtractedOffer(group(COMPANY, text), group(ROLE, text), currency(text),
                amount(CTC, text), amount(FIXED, text), amount(VARIABLE, text));
    }

    /** Number of heuristic-only risk points for the text signals produced by {@link #analyze}. */
    public static int pointsFor(String signal) {
        if (signal.startsWith("Letter asks the candidate to pay")) return 20;
        if (signal.startsWith("Letter uses a free webmail")) return 10;
        return 0;
    }

    private static String group(Pattern p, String text) {
        Matcher m = p.matcher(text);
        if (!m.find()) return null;
        String v = m.group(1).trim();
        return v.isEmpty() ? null : (v.length() > 150 ? v.substring(0, 150) : v);
    }

    static BigDecimal amount(Pattern p, String text) {
        Matcher m = p.matcher(text);
        if (!m.find()) return null;
        String digits = m.group(1).replace(",", "");
        if (digits.isEmpty()) return null;
        BigDecimal v;
        try {
            v = new BigDecimal(digits);
        } catch (NumberFormatException e) {
            return null;
        }
        String unit = m.group(2) == null ? "" : m.group(2).toLowerCase();
        if (unit.equals("lpa") || unit.startsWith("lakh") || unit.startsWith("lac") || unit.equals("l")) {
            v = v.multiply(BigDecimal.valueOf(100_000));
        } else if (unit.startsWith("crore") || unit.equals("cr")) {
            v = v.multiply(BigDecimal.valueOf(10_000_000));
        } else if (unit.equals("k")) {
            v = v.multiply(BigDecimal.valueOf(1_000));
        }
        return v.stripTrailingZeros().scale() < 0 ? v.setScale(0) : v;
    }

    private static String currency(String text) {
        if (text.matches("(?s).*(INR|Rs\\.|₹|lakh|LPA).*")) return "INR";
        if (text.matches("(?s).*(USD|US\\$|\\$).*")) return "USD";
        if (text.matches("(?s).*(EUR|€).*")) return "EUR";
        if (text.matches("(?s).*(GBP|£).*")) return "GBP";
        return null;
    }
}
