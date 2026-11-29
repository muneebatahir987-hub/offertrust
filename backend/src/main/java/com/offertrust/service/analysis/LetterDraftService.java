package com.offertrust.service.analysis;

import com.offertrust.domain.Organization;
import com.offertrust.domain.User;
import com.offertrust.web.dto.Dtos.DraftLetterRequest;
import com.offertrust.web.dto.Dtos.DraftLetterResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

/**
 * Drafts an Offer Letter body for a Recruiter: Adaption AI, then Gemini, then a deterministic template.
 * The draft is only text returned to the Recruiter for editing; nothing is saved until the Offer is issued.
 */
@Service
@RequiredArgsConstructor
public class LetterDraftService {
    static final int MAX_CHARS = 6000;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    static final String SYSTEM = """
            You write professional, warm and concise employment / internship offer letters for a verified employer.
            Rules:
            - Output plain text only: no markdown, no asterisks, no headings with #, no code fences.
            - Use ONLY the facts provided. Never invent salary figures, benefits, dates, addresses or clauses.
            - Never ask the candidate to pay any fee, deposit or charge.
            - Do not use placeholders like [Name] or [Date]; omit anything not provided.
            - 180-320 words. Structure: greeting, offer of the role, compensation breakdown, joining date and location
              if given, validity of the offer and how to accept, a short closing, then sign-off with the recruiter's
              name, title "Recruiter" and the organization name.
            """;

    private final AdaptionAiAnalyzer adaption;
    private final GeminiAnalyzer gemini;

    public DraftLetterResponse draft(User recruiter, Organization org, String candidateName, DraftLetterRequest r) {
        String cur = r.currency() == null || r.currency().isBlank() ? "INR" : r.currency().trim().toUpperCase();
        String facts = facts(recruiter, org, candidateName, r, cur);

        Optional<String> ai = adaption.complete(SYSTEM, facts, 4000);
        if (ai.isPresent()) return new DraftLetterResponse(AdaptionAiAnalyzer.NAME, adaption.model(), clean(ai.get()));
        ai = gemini.complete(SYSTEM, facts);
        if (ai.isPresent()) return new DraftLetterResponse(GeminiAnalyzer.NAME, gemini.model(), clean(ai.get()));
        return new DraftLetterResponse("template", null, template(recruiter, org, candidateName, r, cur));
    }

    private static String facts(User recruiter, Organization org, String candidateName, DraftLetterRequest r, String cur) {
        StringBuilder sb = new StringBuilder("Write the offer letter body using these facts:\n");
        sb.append("Organization: ").append(org.getName()).append(" (").append(org.getDomain()).append(")\n");
        sb.append("Candidate name: ").append(candidateName).append('\n');
        sb.append("Role: ").append(r.roleTitle().trim()).append('\n');
        sb.append("Annual CTC: ").append(amount(r.ctcAmount())).append(' ').append(cur).append('\n');
        sb.append("Fixed component: ").append(amount(r.fixedAmount())).append(' ').append(cur).append('\n');
        sb.append("Variable component: ").append(amount(r.variableAmount())).append(' ').append(cur).append('\n');
        if (r.joiningDate() != null) sb.append("Joining date: ").append(DATE.format(r.joiningDate())).append('\n');
        if (r.location() != null && !r.location().isBlank()) sb.append("Location: ").append(r.location().trim()).append('\n');
        if (r.expiresAt() != null) sb.append("Offer valid until: ").append(DATE.format(r.expiresAt())).append('\n');
        if (r.notes() != null && !r.notes().isBlank()) sb.append("Additional notes from recruiter: ").append(r.notes().trim()).append('\n');
        sb.append("Recruiter: ").append(recruiter.getFullName()).append(" <").append(recruiter.getEmail()).append(">\n");
        sb.append("Mention that the offer can be verified on OfferTrust using the Offer ID printed at the top of the letter.");
        return sb.toString();
    }

    static String template(User recruiter, Organization org, String candidateName, DraftLetterRequest r, String cur) {
        StringBuilder sb = new StringBuilder();
        sb.append("Dear ").append(candidateName).append(",\n\n");
        sb.append("We are delighted to offer you the position of ").append(r.roleTitle().trim()).append(" at ")
                .append(org.getName()).append(". We were impressed by your skills and believe you will be a valuable addition to our team.\n\n");
        sb.append("Your annual cost to company (CTC) will be ").append(amount(r.ctcAmount())).append(' ').append(cur)
                .append(", comprising a fixed component of ").append(amount(r.fixedAmount())).append(' ').append(cur)
                .append(" and a variable component of ").append(amount(r.variableAmount())).append(' ').append(cur).append(".\n\n");
        if (r.joiningDate() != null || (r.location() != null && !r.location().isBlank())) {
            sb.append("You are expected to join");
            if (r.joiningDate() != null) sb.append(" on ").append(DATE.format(r.joiningDate()));
            if (r.location() != null && !r.location().isBlank()) sb.append(" at our ").append(r.location().trim()).append(" office");
            sb.append(".\n\n");
        }
        if (r.notes() != null && !r.notes().isBlank()) sb.append(r.notes().trim()).append("\n\n");
        sb.append("This offer");
        if (r.expiresAt() != null) sb.append(" is valid until ").append(DATE.format(r.expiresAt())).append(" and");
        sb.append(" can be verified at any time on OfferTrust using the Offer ID printed at the top of this letter. ")
                .append(org.getName()).append(" will never ask you to pay any fee or deposit as part of hiring.\n\n");
        sb.append("We look forward to welcoming you.\n\n");
        sb.append("Sincerely,\n").append(recruiter.getFullName()).append("\nRecruiter, ").append(org.getName());
        return sb.toString();
    }

    /** Strips markdown/code fences an LLM may add despite instructions, and caps the length. */
    static String clean(String text) {
        String t = text.replaceAll("(?m)^```[a-zA-Z]*\\s*$", "")
                .replace("**", "")
                .replaceAll("(?m)^#{1,6}\\s*", "")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
        return t.length() > MAX_CHARS ? t.substring(0, MAX_CHARS) : t;
    }

    private static String amount(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }
}
